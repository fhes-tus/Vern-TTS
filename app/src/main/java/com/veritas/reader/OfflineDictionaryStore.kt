package com.veritas.reader

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement
import android.system.Os
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile

/** A replaceable, separate, read-only dictionary. Books, vocabulary and voice files are untouched. */
internal object OfflineDictionaryStore {
    /** Held for a moment by whoever reads or replaces the file, so that a book can be read with it while an update is built. */
    private val lock = Any()
    /** Held by whoever builds a pack or clears what a build left. Taken before [lock]. */
    private val building = Any()
    private fun root(context: Context) = File(context.noBackupFilesDir, "offline-dictionary").apply { mkdirs() }
    private fun pack(context: Context) = EnglishDictionaryPack.installed(root(context).list().orEmpty().toSet())
    private fun file(context: Context): File = File(root(context), (pack(context) ?: EnglishDictionaryPack.CURRENT).file)
    fun isInstalled(context: Context): Boolean = file(context).isFile

    fun info(context: Context): DictionaryPackInfo? = synchronized(lock) {
        val pack = pack(context) ?: return@synchronized null
        val source = File(root(context), pack.file)
        runCatching { open(source).use { db ->
            require(db.version == pack.version)
            db.rawQuery("SELECT value FROM metadata WHERE key='sha256'", null).use { c ->
                require(c.moveToFirst() && c.getString(0) == pack.sha256)
            }
            val words = db.rawQuery("SELECT value FROM metadata WHERE key='words'", null).use { c ->
                require(c.moveToFirst()); c.getString(0).toInt()
            }
            DictionaryPackInfo(words, source.length(), pack.edition, pack != EnglishDictionaryPack.CURRENT)
        } }.getOrNull()
    }

    fun lookup(context: Context, input: String): DictionaryEntry? = synchronized(lock) {
        val word = WordNetDictionary.query(input) ?: return@synchronized null
        val source = file(context)
        if (!source.isFile) return@synchronized null
        open(source).use { db ->
            fun find(lemma: String): DictionaryEntry? {
                val found = mutableListOf<Pair<String, DictionarySense>>()
                db.rawQuery("""SELECT s.pos,s.gloss,s.words,e.rank${if (db.version >= 2) ",s.examples" else ""} FROM entries e JOIN synsets s
                    ON e.pos=s.pos AND e.offset=s.offset WHERE e.lemma=?
                    ORDER BY CASE e.pos WHEN 'n' THEN 0 WHEN 'v' THEN 1 WHEN 'a' THEN 2 ELSE 3 END,e.rank LIMIT 200""",
                    arrayOf(lemma)).use { c -> while (c.moveToNext()) {
                    val pos = c.getString(0)
                    val words = c.getString(2).split('\n')
                    if (db.version < 2) found.add(pos to WordNetDictionary.sense(pos, c.getString(1), words, lemma))
                    else found.add("$pos${c.getLong(3) / RANKS}" to WordNetDictionary.sense(pos, c.getString(1),
                        c.getString(4).split('\n').filter(String::isNotEmpty), words, lemma))
                } }
                val said = mutableMapOf<String, MutableList<Said>>()
                if (db.version >= 2 && found.isNotEmpty()) db.rawQuery("SELECT pos,homograph,ipa,variety FROM pronunciations WHERE lemma=? ORDER BY rowid", arrayOf(lemma)).use { c ->
                    while (c.moveToNext()) said.getOrPut("${c.getString(0)}${c.getLong(1)}") { mutableListOf() }.add(Said(c.getString(2), c.getString(3)))
                }
                val country = android.content.res.Resources.getSystem().configuration.locales[0].country
                val senses = WordNetDictionary.fair(found) { it.first }.map { (way, sense) -> sense.copy(pronunciation = PronunciationChoice.pick(said[way].orEmpty(), country)) }
                return senses.takeIf { it.isNotEmpty() }?.let { PronunciationChoice.entry(word, lemma, it) }
            }
            // Prefer the literal entry (.22 and 'hood are real headwords), then ignore
            // surrounding selection punctuation before trying recorded/regular word forms.
            for (form in listOf(word, word.trim { !it.isLetterOrDigit() }).filter(String::isNotBlank).distinct()) {
                find(form)?.let { return@synchronized it }
                val exceptions = mutableListOf<String>()
                db.rawQuery("SELECT lemma FROM exceptions WHERE form=? ORDER BY rowid LIMIT 16", arrayOf(form))
                    .use { c -> while (c.moveToNext()) exceptions.add(c.getString(0)) }
                for (candidate in (exceptions + WordNetDictionary.candidateForms(form)).distinct()) {
                    find(candidate)?.let { return@synchronized it }
                }
            }
            null
        }
    }

    fun suggestions(context: Context, input: String): List<String> = synchronized(lock) {
        val word = WordNetDictionary.query(input) ?: return@synchronized emptyList()
        val source = file(context)
        if (!source.isFile) return@synchronized emptyList()
        val escaped = word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        open(source).use { db -> db.rawQuery("SELECT DISTINCT lemma FROM entries WHERE lemma LIKE ? ESCAPE '\\' ORDER BY lemma LIMIT 8",
            arrayOf("$escaped%")).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } } }
    }

    /** Indexed keyset pages keep the full word list out of memory and never save vocabulary. */
    fun browse(context: Context, prefix: String = "", after: String? = null, pageSize: Int = 40): DictionaryWordPage {
        require(pageSize in 1..100)
        val normalized = if (prefix.isBlank()) "" else WordNetDictionary.query(prefix)
            ?: return DictionaryWordPage(emptyList(), false)
        val cursor = after?.let { WordNetDictionary.query(it) ?: return DictionaryWordPage(emptyList(), false) }
        val source = file(context)
        if (!source.isFile) return DictionaryWordPage(emptyList(), false)
        val escaped = normalized.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        val limitStr = (pageSize + 1).toString()
        val sql: String
        val args: Array<String>
        if (normalized.isBlank()) {
            if (cursor == null) {
                sql = "SELECT DISTINCT lemma FROM entries ORDER BY lemma LIMIT ?"
                args = arrayOf(limitStr)
            } else {
                sql = "SELECT DISTINCT lemma FROM entries WHERE lemma > ? ORDER BY lemma LIMIT ?"
                args = arrayOf(cursor, limitStr)
            }
        } else {
            if (cursor == null) {
                sql = "SELECT DISTINCT lemma FROM entries WHERE lemma LIKE ? ESCAPE '\\' ORDER BY lemma LIMIT ?"
                args = arrayOf("$escaped%", limitStr)
            } else {
                sql = "SELECT DISTINCT lemma FROM entries WHERE lemma LIKE ? ESCAPE '\\' AND lemma > ? ORDER BY lemma LIMIT ?"
                args = arrayOf("$escaped%", cursor, limitStr)
            }
        }
        val words = runCatching {
            open(source).use { db ->
                db.rawQuery(sql, args).use { c ->
                    buildList { while (c.moveToNext()) add(c.getString(0)) }
                }
            }
        }.getOrElse { emptyList() }
        return DictionaryWordPage(words.take(pageSize), words.size > pageSize)
    }

    fun remove(context: Context) = synchronized(building) {
        synchronized(lock) {
            for (pack in listOf(EnglishDictionaryPack.PREVIOUS, EnglishDictionaryPack.CURRENT)) File(root(context), pack.file).let { source ->
                require(!source.exists() || source.delete()) { "Could not remove the dictionary. Try again." }
            }
        }
        clearInterrupted(context)
    }

    fun clearInterrupted(context: Context): Unit = synchronized(building) {
        clearStages(context)
        File(context.cacheDir, "offline-dictionary").listFiles().orEmpty()
            .filter { it.isFile && it.name.matches(Regex("download-[0-9a-f-]{36}\\.zip")) }.forEach { it.delete() }
    }

    private fun clearStages(context: Context) = root(context).listFiles().orEmpty()
        .filter { it.isDirectory && it.name.matches(Regex("staging-[0-9a-f-]{36}")) }.forEach { it.deleteRecursively() }

    private fun open(source: File): SQLiteDatabase = SQLiteDatabase.openDatabase(source.absolutePath, null, SQLiteDatabase.OPEN_READONLY)

    /** Builds the current edition beside the one in use, which stays until the new one is complete. */
    fun install(context: Context, archive: File, checkActive: () -> Unit = {}, progress: (Int) -> Unit = {}): DictionaryPackInfo = synchronized(building) {
        val pack = EnglishDictionaryPack.CURRENT
        val digest = MessageDigest.getInstance("SHA-256")
        require(archive.length() == pack.downloadBytes) { "Dictionary download is incomplete." }
        archive.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { checkActive(); val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        require(digest.digest().joinToString("") { "%02x".format(it) } == pack.sha256) { "Dictionary download could not be verified." }
        require(FreeSpace.reserve(root(context), 160L * 1024 * 1024, context)) { "Free some storage before installing the dictionary." }
        // A killed process cannot run finally; remove only this installer's own old stages.
        clearStages(context)
        val staging = File(root(context), "staging-${UUID.randomUUID()}").apply { require(mkdirs()) }
        val built = File(staging, "dictionary.sqlite")
        try {
            SQLiteDatabase.openOrCreateDatabase(built, null).use { db ->
                db.execSQL("CREATE TABLE synsets(pos TEXT NOT NULL,offset INTEGER NOT NULL,gloss TEXT NOT NULL,words TEXT NOT NULL,examples TEXT NOT NULL,PRIMARY KEY(pos,offset))")
                db.execSQL("CREATE TABLE entries(lemma TEXT COLLATE NOCASE NOT NULL,pos TEXT NOT NULL,rank INTEGER NOT NULL,offset INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE exceptions(form TEXT NOT NULL,lemma TEXT NOT NULL)")
                db.execSQL("CREATE TABLE pronunciations(lemma TEXT COLLATE NOCASE NOT NULL,pos TEXT NOT NULL,homograph INTEGER NOT NULL,ipa TEXT NOT NULL,variety TEXT)")
                db.execSQL("CREATE TABLE metadata(key TEXT PRIMARY KEY,value TEXT NOT NULL)")
                db.beginTransaction()
                try {
                    fill(db, archive, checkActive, progress)
                    checkActive()
                    db.execSQL("CREATE INDEX entry_lemma ON entries(lemma)")
                    db.execSQL("CREATE INDEX exception_form ON exceptions(form)")
                    db.execSQL("CREATE INDEX pronunciation_lemma ON pronunciations(lemma)")
                    db.rawQuery("SELECT 1 FROM entries e LEFT JOIN synsets s ON e.pos=s.pos AND e.offset=s.offset WHERE s.offset IS NULL LIMIT 1", null)
                        .use { require(!it.moveToFirst()) { "Dictionary references are incomplete." } }
                    val words = db.rawQuery("SELECT COUNT(DISTINCT lemma) FROM entries", null).use { it.moveToFirst(); it.getInt(0) }
                    require(words in 100_000..250_000)
                    db.compileStatement("INSERT INTO metadata VALUES(?,?)").use { insert ->
                        for ((key, value) in mapOf("sha256" to pack.sha256, "words" to words.toString(), "source" to EnglishDictionaryPack.SOURCE,
                            "credit" to EnglishDictionaryPack.CREDIT, "license" to EnglishDictionaryPack.LICENSE)) {
                            insert.bindString(1, key); insert.bindString(2, value); insert.executeInsert()
                        }
                    }
                    db.version = pack.version
                    checkActive(); db.setTransactionSuccessful()
                } finally { db.endTransaction() }
            }
            checkActive()
            synchronized(lock) { Os.rename(built.absolutePath, File(root(context), pack.file).absolutePath) }
            val info = info(context) ?: error("Dictionary installation could not be verified.")
            synchronized(lock) { File(root(context), EnglishDictionaryPack.PREVIOUS.file).delete() }
            info
        } finally { staging.deleteRecursively() }
    }

    /** One file of the archive at a time, so that the whole dictionary is never in memory. */
    private fun fill(db: SQLiteDatabase, archive: File, checkActive: () -> Unit, progress: (Int) -> Unit) = ZipFile(archive).use { zip ->
        val files = zip.entries().asSequence().filterNot { it.isDirectory }.toList()
        require(files.size <= 120 && files.map { it.name }.distinct().size == files.size && files.all { it.name.matches(Regex("src/yaml/[A-Za-z0-9._-]+\\.json")) }) { "Dictionary package is not as expected." }
        require(files.all { it.size in 1..4L * 1024 * 1024 } && files.sumOf { it.size } <= 60L * 1024 * 1024) { "Dictionary package is too large." }
        val synset = db.compileStatement("INSERT INTO synsets VALUES(?,?,?,?,?)")
        val entry = db.compileStatement("INSERT INTO entries VALUES(?,?,?,?)")
        val exception = db.compileStatement("INSERT INTO exceptions VALUES(?,?)")
        val said = db.compileStatement("INSERT INTO pronunciations VALUES(?,?,?,?,?)")
        var rows = 0
        var bytes = 0L
        fun SQLiteStatement.add(vararg values: Any?) {
            if (++rows % 256 == 0) checkActive()
            clearBindings()
            values.forEachIndexed { index, value -> when (value) { is Long -> bindLong(index + 1, value); is String -> bindString(index + 1, value) } }
            executeInsert()
        }
        for (file in files) {
            checkActive()
            val name = file.name.substringAfterLast('/')
            val json = zip.getInputStream(file).use { String(it.readBytes(), Charsets.UTF_8) }
            if (WordNetJson.hasSynsets(name)) WordNetJson.synsets(json).forEach {
                synset.add(it.pos, WordNetJson.offset(it.id), it.definition, it.words.joinToString("\n"), it.examples.joinToString("\n") { example -> example.replace('\n', ' ') })
            } else if (WordNetJson.hasEntries(name)) WordNetJson.entries(json).forEach { word ->
                val lemma = WordNetDictionary.query(word.lemma) ?: error("Invalid dictionary headword.")
                word.synsets.forEachIndexed { index, id -> entry.add(lemma, word.pos, word.homograph * RANKS + index, WordNetJson.offset(id)) }
                word.forms.forEach { form -> exception.add(WordNetDictionary.query(form) ?: error("Invalid word form."), lemma) }
                word.said.forEach { said.add(lemma, word.pos, word.homograph.toLong(), it.ipa, it.variety) }
            }
            bytes += file.size
            progress((bytes * 95 / files.sumOf { it.size }).toInt())
        }
        listOf(synset, entry, exception, said).forEach { it.close() }
    }

    /** The rank of a meaning starts with the number of its homograph. */
    private const val RANKS = 1_000L
}
