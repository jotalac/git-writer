# TODO

## high priority

- add some time to finish the sync on ios devices when the app closes - solution from reddit: `wrapping that one sync in beginBackgroundTask would give it time to finish.`
- instead of the manage notebook dialog, there will be delete notebook in the first menu when notebook is clicked
- fix the sync error `Commit on repo without HEAD currently not supported` (desktop/android) - probably a damaged `.git/refs/heads/<branch>` (full of zero bytes) after a windows crash or forced shutdown:
  - prevent: make jgit flush its files to the disk - git config `core.fsyncRefFiles` and `core.fsyncObjectFiles` = true (both are off by default)
  - repair: before a sync, when the branch file is damaged, restore the last commit id from `.git/logs/HEAD`
- $ sign should also have a pair autocomplete
- autocorrect suggestions should be first in the menu
- error in image reademe/images/ .... 22.12 - offset error - fix it
- next to the settings button in the sidebar there will be a question mark button - it will show all the shortcuts in the app and some basic theory (i guess?) - it will be mostly for desktop - but mobile will have also have something there i guess
- in the bottom of the settings where is the github and docs link, there should also be a donate button with the link to the buymeacoffee

## medium priority

- add the freehand drawing - from the: <https://github.com/akshay2211/DrawBox>
- full-text-search across full notebook
- pressing cmd/ctrl+p (shortcut like in vscode) would open a search dialog for searching for a file inside the notebook - searching only in a filenames should be fast
- add some quick menu in the editor where there will be some changes such as changing the spell check language - that is what is change in the settings the most, and have to always go you of the editor

- sync peridocialy even when the app is in the background (like once every 3h) - when when user doesnt have internet connection at the moment of the app open, it would still be up to date (on mobile)
- display diff on conflicted files on sync
- add real check for ssh urls to see if they are reachable - something simillar like the http reachability but for ssh
- support users custom certificates for desktop (Android and iOS already works) - can be easily fixed by configuring the global gitconfig with sslVerify to false for specified domain
- add something like quick note, which it be deleted after the application exit (for some quick test notes)
- add note linking
- add bottom bar - info button and character/word count (add some help to topAppBar - usage, shortcuts in the app,
  markdown cheatsheet, etc.)
- add ctrl+r replace (replace all/current)
- follow clean architecture and introduce UseCases instead of injecting repositories into *r*epositories
- in the settings add possibility to change the commit message
- add nucleus fs-watcher (or other fs watcher)
- fix pdf export -> dont export the compose page -> convert to html for proper text selection and reduced size
- store the repository access tokens and the encryption derived keys in a encrypted store on device eg: Android KeyStore, EncryptedSharedPreferences, iOS/macOS keychain, windows credentials manager, linux secret service
- make section collapsible, like in obsidian, eg. everything under h1 can be collased

## other ideas - lower priority  

- add support for mermaid diagrams - probably not
- make file header like in obsidian - the file heading will show the file name changing the header will change the filename - probably not
- when note is opened and image is clicked from the sidebar, make the image appear on new tab
- share notes on mobile? like normal share button to quickshare, email ...
- in the file tree show which files are modified (based on the git status)
- when renaming image resource – refactor the notes to use the new image name?
- add some highlight cursor to the file tree so that i can be operated only with keyboard (f2 for renaming and ctrl+n
  for new file)
- make username and password optional for cloning when cloning public repo – then the sync would be disabled?
- add some overview of the opened note, it will show the headers, and you can jump to the specified header
