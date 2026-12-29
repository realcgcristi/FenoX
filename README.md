<h1 align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="88" alt=""><br>
  FenoX
</h1>

<p align="center">Fenox, reimagined.</p>

<p align="center">
  <a href="#get-it">get it</a> ·
  <a href="#remote-storage">remote storage</a> ·
  <a href="#build">build</a> ·
  <a href="https://github.com/realcgcristi/FenoX/actions/workflows/build.yml">ci</a>
</p>

i wanted the shortcuts from file manager+, the layout from samsung my files and a few of my favorite bits from mixplorer

also i should be able to change one line in a config file without installing a whole other app

so here's FenoX. a file manager for android with a monochrome material 3 expressive ui, google sans flex and a theme that follows your phone

## get it

open the [latest successful build](https://github.com/realcgcristi/FenoX/actions/workflows/build.yml?query=is%3Asuccess), grab `FenoX` under artifacts, unzip it and install the debug apk

android 7 or newer. allow file access if you want to browse local storage. you can connect a folder through the android file picker without giving the app access to everything

material 3 is the default. if you like the way files looks on ios, go to settings and pick liquid glass. you can turn down the transparency there too

## stuff you can do

- jump straight into downloads, documents, photos, videos, music or files modified in the last week
- switch between a list and a grid with photo and video previews. each folder remembers its view and sort order
- search by name, type or date, even inside subfolders. leave the name blank if all you remember is that it was a photo from last week
- long press to select files, copy or move them, rename, share, zip or extract
- open the folder menu to make a file or folder, show hidden files, check folder sizes or bookmark where you are
- open a pdf, zoom into a photo or edit code with line numbers, syntax highlighting, find and replace and undo
- undo a delete or restore files from trash. they use space until you delete them for good
- play music in the background, rearrange the queue, change playback speed and set a sleep timer
- skip 10 seconds either way, mute, loop or fit a video to your screen. lock the controls if you keep bumping them
- see what's eating your storage and jump into app info from the apps list

the editor handles files up to 256 KiB. tap the three dots to jump to a line, change the syntax, wrap lines or turn off syntax colors if you want everything monochrome

cancel a copy or move and the finished files stay where they are. the rest stay on the clipboard so you can pick up where you left off

downloads opens with the most recently modified files first. tap sort to change that or reset the folder view

long press a file and pick more to copy its path, jump to its folder from search or open it in another app

## remote storage

connect a folder from an installed storage provider or enter a server address under remote storage

- `https://` for webdav
- `ftps://` for explicit ftp over tls
- `ftp://` for plain ftp. this sends your password and files unencrypted

tap a file to download it or use upload to pick one from your phone. direct connections only keep your password for the session. android remembers the folders you connect until you disconnect them

## updates

open settings and tap check for updates. you can view releases in your browser while signed in to github. for an in-app check, use a fine-grained token with read-only contents access to just this repo. FenoX doesn't save it

this checks stable releases, not every actions build

## build

jdk 17 and android sdk 37.0

```sh
./gradlew check assembleDebug
```

the apk ends up in `app/build/outputs/apk/debug/`

## credits

forked from [nighter000/Fenox](https://github.com/nighter000/Fenox). thanks to nighter for the original app

[apache 2.0](LICENSE) · [google sans flex](app/src/main/assets/google_sans_flex_OFL.txt) · [backdrop](https://github.com/Kyant0/AndroidLiquidGlass) · [highlights](https://github.com/SnipMeDev/Highlights)
