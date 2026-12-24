package com.veritas.reader

/**
 * One picture of a page: picture n of the list belongs to the marker [[VERITAS_IMAGE:n]] in the stored text.
 * [crop] is the part that is shown, null for all of it. [description] is what the writer said it shows.
 */
internal data class PageSource(val path: String, val crop: SlideBox? = null, val description: String = "", val load: () -> ByteArray)

internal fun pageSources(document: DocxDocument, page: Int): List<PageSource> =
    document.pages.firstOrNull { it.pageNumber == page }?.blocks.orEmpty().filterIsInstance<DocxBlock.Image>()
        .map { picture -> PageSource(picture.path, description = picture.description) { picture.imageBytes } }

internal fun pageSources(book: EpubBook, page: Int): List<PageSource> =
    book.chapters.firstOrNull { it.number == page }?.let { chapter ->
        chapter.blocks.filterIsInstance<DocBlock.Image>().mapIndexed { index, image -> PageSource(image.path, description = image.description) { chapter.images[index] } }
    }.orEmpty()

internal fun pageSources(deck: PptxDeck, page: Int): List<PageSource> =
    deck.slides.firstOrNull { it.number == page }?.pictures.orEmpty().map { picture ->
        PageSource(picture.path, picture.crop.takeIf { it != SlideBox.WHOLE }, picture.description) { deck.media[picture.path] ?: ByteArray(0) }
    }
