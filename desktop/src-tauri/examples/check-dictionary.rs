// Downloads and installs the dictionary into the empty folder given, the same way the app does.
use std::{path::PathBuf, sync::Arc, time::Duration};
fn main() {
    let root = PathBuf::from(std::env::args().nth(1).expect("an empty folder"));
    let manager = Arc::new(vern_desktop_lib::dictionary::DictionaryManager::new(root));
    manager.start_download().expect("start");
    loop {
        std::thread::sleep(Duration::from_millis(500));
        let (pack, state) = manager.status().expect("status");
        if state.is_downloading {
            continue;
        }
        println!("pack: {pack:?}\nerror: {:?}", state.error);
        for word in ["cities", "lead", "they're"] {
            println!(
                "{word}: {:?}",
                manager.lookup(word).expect("lookup").map(|entry| (
                    entry.headword,
                    entry.senses.len(),
                    entry.senses.first().map(|s| s.definition.clone())
                ))
            );
        }
        std::process::exit(if pack.is_some() { 0 } else { 1 });
    }
}
