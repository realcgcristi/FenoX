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

## stuff you can do

- jump straight into downloads, documents, photos, videos, music or files modified in the last week
- switch between a list and a grid with photo and video previews
- search inside subfolders and see where each match lives
- long press to select files, copy or move them, rename, share, zip or extract
- open the folder menu to make a file or folder, show hidden files, check folder sizes or bookmark where you are
- open a pdf, zoom into a photo or edit code with line numbers, syntax highlighting, find and replace and undo
- play music in the background and move stuff around in the queue
- see what's eating your storage and jump into app info from the apps list

the editor handles files up to 256 KiB. tap the three dots to jump to a line, change the syntax, wrap lines or turn off syntax colors if you want everything monochrome

long press a file and pick more, then open with if you want to use another app

## remote storage

connect a folder from an installed storage provider or enter a server address under remote storage

- `https://` for webdav
- `ftps://` for explicit ftp over tls
- `ftp://` for plain ftp. this sends your password and files unencrypted

tap a file to download it or use upload to pick one from your phone. direct connections only keep your password for the session. android remembers the folders you connect until you disconnect them

## build

jdk 17 and android sdk 37.0

```sh
./gradlew check assembleDebug
```

the apk ends up in `app/build/outputs/apk/debug/`

## credits

forked from [nighter000/Fenox](https://github.com/nighter000/Fenox). thanks to nighter for the original app

[apache 2.0](LICENSE) · [google sans flex](app/src/main/assets/google_sans_flex_OFL.txt)
