<h1 align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="88" alt=""><br>
  FenoX
</h1>

<p align="center">Fenox, reimagined.</p>

<p align="center">
  <a href="https://github.com/realcgcristi/FenoX/releases">releases</a> ·
  <a href="#remote-storage">remote storage</a> ·
  <a href="#build">build</a> ·
  <a href="https://github.com/realcgcristi/FenoX/actions/workflows/build.yml">ci</a>
</p>

i wanted the shortcuts from file manager+, the layout from samsung my files and a few of my favorite bits from mixplorer

also i should be able to change one line in a config file without installing a whole other app

so here's FenoX. a file manager for android with a monochrome material 3 expressive ui, google sans flex and a theme that follows your phone

## get it

grab the apk from [releases](https://github.com/realcgcristi/FenoX/releases) and install it

android 7 or newer. allow file access if you want to browse local storage. you can connect a folder through the android file picker without giving the app access to everything

material 3 is the default. if you like the way files looks on ios, go to settings and pick liquid glass. you can turn down the transparency there too

FenoX follows your phone's language. want to use a different one? go to settings > language and search by name or country. all 74 languages work offline

## stuff you can do

- jump straight into downloads, documents, photos, videos, music or files modified in the last week
- hold a photo, video, song or document to preview it, share it, open its folder or move it to trash
- tap the pencil on the home screen to pin, hide or move shortcuts around
- tap a file icon for quick look. swipe between files or tap the name to open one
- see photos, video frames, pdf covers, album art and apk icons in your folders
- pinch the grid to change how many files fit on a row. each folder remembers its view and sort order
- drag the scrollbar in big folders to jump by letter, date or size
- swipe right to go back and left to go forward. folder history is in the three dot menu
- search by name, type or date, even inside subfolders. leave the name blank if all you remember is that it was a photo from last week
- hold and drag to select a bunch of files, then copy, move, rename, share, zip or extract
- open dual panes from the folder menu, drag files across and pick copy or move
- open the folder menu to make a file or folder, show hidden files, check folder sizes or bookmark where you are
- open a pdf, zoom into a photo or edit code with line numbers, syntax highlighting, find and replace and undo
- undo a delete or restore files from trash. they use space until you delete them for good
- play music in the background, rearrange the queue, change playback speed and set a sleep timer
- tap the lyrics icon next to the queue. tap a timed line to jump to it or follow along word by word
- skip 10 seconds either way, mute, loop or fit a video to your screen. lock the controls if you keep bumping them
- change video speed from 0.25× to 3×. tap cc to switch audio tracks, pick subtitles or adjust their size
- see what's eating your storage and jump into app info from the apps list

the editor handles files up to 256 KiB. tap the three dots to jump to a line, change the syntax, wrap lines or turn off syntax colors if you want everything monochrome

local copies and moves keep going in the background. tap the progress bar to see the queue, pause, resume or cancel. finished files stay where they are if you cancel. force stopping the app or restarting your phone clears the queue

want more files on screen? turn on compact mode in settings

downloads opens with the most recently modified files first. tap sort to change that or reset the folder view

long press a file and pick more to copy its path, jump to its folder from search or open it in another app

## subtitles and lyrics

put `Movie.srt` next to `Movie.mp4` and FenoX picks it up. you can also open an srt, vtt, ass or ssa file from the cc menu and adjust the delay

lyrics come from the song itself or a matching `.lrc` or `.ttml` file. word sync needs word timestamps

[Better Lyrics](https://docs.betterlyrics.org/) is off by default. turn it on in lyrics settings to look up missing lyrics. FenoX only sends the title, artist, album and duration when you open lyrics and there's nothing local

## remote storage

connect a folder from an installed storage provider or enter a server address under remote storage

- `https://` for webdav
- `ftps://` for explicit ftp over tls
- `ftp://` for plain ftp. this sends your password and files unencrypted

tap a file to download it or use upload to pick one from your phone. direct connections only keep your password for the session. android remembers the folders you connect until you disconnect them

## updates

open settings and tap check for updates. if there's a newer stable version, tap view releases to grab the apk

## build

jdk 17 and android sdk 37.0

```sh
./gradlew check assembleDebug
```

the apk ends up in `app/build/outputs/apk/debug/`

## credits

forked from [nighter000/Fenox](https://github.com/nighter000/Fenox). thanks to nighter for the original app

some translations use labels from [android](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/res/res/) and [its files app](https://android.googlesource.com/platform/packages/apps/DocumentsUI/+/refs/heads/main/res/). the translations are machine-assisted. if something sounds off, [let me know](https://github.com/realcgcristi/FenoX/issues)

[apache 2.0](LICENSE) · [google sans flex](app/src/main/assets/google_sans_flex_OFL.txt) · [backdrop](https://github.com/Kyant0/AndroidLiquidGlass) · [highlights](https://github.com/SnipMeDev/Highlights)
