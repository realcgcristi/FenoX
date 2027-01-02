package com.local.filemanager.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Filter
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.TouchApp
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import com.local.filemanager.ui.icons.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.MainActivity
import com.local.filemanager.R
import androidx.compose.foundation.layout.size
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup

@Composable
internal fun upgrade(hasAccess: Boolean): Boolean {
  val activity = LocalActivity.current as? MainActivity ?: return false
  if (!hasAccess || activity.shortcut.value != null) return false
  val prefs = remember { activity.getSharedPreferences("fm_updates", Context.MODE_PRIVATE) }
  val info = remember { activity.packageManager.getPackageInfo(activity.packageName, 0) }
  val version = info.versionName.orEmpty()
  var show by rememberSaveable(version) {
    mutableStateOf(info.lastUpdateTime > info.firstInstallTime && prefs.getString("seen", null) != version)
  }
  LaunchedEffect(version) {
    if (prefs.getString("seen", null) != version) prefs.edit().putString("seen", version).apply()
  }
  if (show) WhatsNew(version) { show = false }
  return show
}

@Composable
internal fun WhatsNew(version: String, close: () -> Unit) {
  var languages by rememberSaveable { mutableStateOf(false) }
  var expanded by rememberSaveable { mutableStateOf("") }
  val previous = remember {
    listOf(
      Icons.AutoMirrored.Rounded.Undo to R.string.new_undo,
      Icons.Rounded.DriveFileMove to R.string.new_smart,
      Icons.Rounded.Filter to R.string.new_similar,
      Icons.Rounded.DocumentScanner to R.string.new_ocr,
      Icons.Rounded.Sell to R.string.new_tags,
      Icons.Rounded.TouchApp to R.string.new_shortcuts,
      Icons.Rounded.Downloading to R.string.new_updates,
    )
  }
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = close,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.app_name) + " " + version, style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.whats_new))
      }
    },
    text = {
      Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        val english = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "en"
        @Composable
        fun change(symbol: ImageVector, text: String, vararg labels: Int) {
          val parts = mutableListOf<String>()
          for (id in labels) parts.add(stringResource(id))
          Note(symbol, if (english) text else parts.joinToString(" · "))
        }
        Note(Icons.Rounded.DesktopWindows, if (english) "try kin, sgi fsn, xperia timescape, lg arena, pebble time, risc os and courier"
          else stringResource(R.string.interface_style) + " · KIN · SGI fsn · Timescape · Arena · Pebble · RISC OS · Courier")
        change(Icons.Rounded.Palette, "compare two themes on the same files and try the new fonts", R.string.styles_compare)
        change(Icons.Rounded.FolderCopy, "link both panes and check which links a move would break", R.string.linked_panes, R.string.affected_links)
        change(Icons.Rounded.Downloading, "pick up a download where it stopped and see which files still need a backup", R.string.transfer_resume, R.string.coverage_check)
        change(Icons.Rounded.Dns, "send files with localsend and open a nas folder in the android picker", R.string.localsend, R.string.remote_browse)
        change(Icons.Rounded.FolderZip, "compare a zip with a folder before unpacking it", R.string.compare_zip)
        change(Icons.Rounded.PhotoCamera, "pick the best shot in a burst and share a numbered contact sheet", R.string.burst_title, R.string.contact_title)
        change(Icons.Rounded.PictureAsPdf, "turn a printed table into a csv and find words on scanned pages", R.string.table_read, R.string.scan_find)
        change(Icons.Rounded.Subtitles, "cut a clip by picking sentences and bookmark the parts you want to hear again", R.string.cut_text, R.string.moments_title)
        for (release in listOf("7.0", "6.0", "5.0", "4.4", "3.3", "3.2", "3.1", "3.0", "2.9", "2.8", "2.7.2", "2.7.1", "2.7", "2.6.1", "2.6", "2.5.1", "2.5", "2.4", "2.3", "2.2", "2.1", "2.0", "1.9", "1.8")) {
          val show = expanded == release
          TextButton({ expanded = if (show) "" else release }, Modifier.crystal()) {
            Text(stringResource(R.string.app_name) + " " + release)
            Icon(if (show) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
          }
          if (show && release == "7.0") {
            Note(Icons.Rounded.DesktopWindows, if (english) "sailfish, inbox, op-1 tape, garmin, gear s2 and lazyvim are here"
              else stringResource(R.string.interface_style) + " · Silica · Inbox · OP-1 · Garmin · Gear S2 · LazyVim")
            change(Icons.Rounded.FolderCopy, "save the tabs, filters and layout on both sides of a workspace", R.string.dual_panes, R.string.workspaces)
            change(Icons.Rounded.Downloading, "leave a download batch for tomorrow or the next time you open the inbox", R.string.download_inbox, R.string.workflow_later)
            change(Icons.Rounded.Dns, "see what needs attention and what other apps can open in the android picker", R.string.workflow_attention, R.string.workflow_picker)
            change(Icons.Rounded.FolderZip, "check for missing companion files and fit a share under a size limit", R.string.workflow_companions, R.string.share_zip)
            change(Icons.Rounded.PictureAsPdf, "compare scanned pages, split a book and keep pdf comments with your notes", R.string.side_compare, R.string.documents_spread, R.string.documents_annotations)
            change(Icons.Rounded.Search, "jump to matching files in archives and preview csv columns before importing", R.string.search_contents, R.string.documents_csv)
            change(Icons.Rounded.Subtitles, "watch with two subtitle tracks or skip silence while listening", R.string.play_secondary, R.string.play_silence)
          }
          if (show && release == "6.0") {
            Note(Icons.Rounded.DesktopWindows, if (english) "try windows mobile 6.5, beos tracker and the nokia n95 menu"
              else stringResource(R.string.interface_style) + " · Windows Mobile 6.5 · BeOS R5 · S60")
            change(Icons.Rounded.FolderCopy, "swap panes, drag the divider and keep separate tabs on each side", R.string.dual_panes, R.string.dual_flip, R.string.tabs)
            change(Icons.Rounded.Search, "find text in archives and jump to matching moments in subtitles", R.string.search_contents, R.string.search_transcripts)
            change(Icons.Rounded.Dns, "get files back from remote trash and manage offline folders together", R.string.remote_trash, R.string.offline_manage)
            change(Icons.Rounded.FolderZip, "make a zip per folder or send a whole folder in one go", R.string.archive_per_folder, R.string.share_zip)
            change(Icons.Rounded.Difference, "compare two pdfs, combine double sided scans and keep reading notes", R.string.side_compare, R.string.media_interleave, R.string.media_notes)
            change(Icons.Rounded.PhotoCamera, "match photos to a gpx track and save motion photo edits as copies", R.string.camera_clock, R.string.media_motion)
            change(Icons.Rounded.Tune, "adjust row height and pass a folder view down to its subfolders", R.string.row_height, R.string.folder_inherit)
          }
          if (show && release == "5.0") {
            change(Icons.Rounded.DesktopWindows, "try apple newton, hold and draw a circle around the files you want", R.string.interface_style, R.string.newton_hint)
            change(Icons.Rounded.FolderCopy, "preview a paste, skip exact copies and see what cleanup would free", R.string.dry_run, R.string.skip_exact, R.string.cleanup_preview)
            change(Icons.Rounded.BookmarkAdd, "group files for one session and keep an eye on transfers in file activity", R.string.collections_title, R.string.file_activity)
            change(Icons.Rounded.Dns, "let someone send a file to this folder over wifi and approve it first", R.string.wifi_drop)
            change(Icons.Rounded.FolderZip, "pack a playlist or markdown project with its files and check archives for damage", R.string.portable_project, R.string.integrity_scan)
            change(Icons.Rounded.PhotoCamera, "pull up a ticket or fix the clock on a batch of photos", R.string.ticket_mode, R.string.camera_clock)
            change(Icons.Rounded.Tune, "check your backups while charging and export a searchable file list", R.string.health_weekly, R.string.inventory)
          }
          if (show && release == "4.4") {
            change(Icons.Rounded.DesktopWindows, "nextstep is here, drop files on the shelf and browse folders side by side", R.string.next_viewer, R.string.shelf_title)
            change(Icons.Rounded.FolderCopy, "back up to a drive or nas, restore a copy and pick what goes to trash", R.string.safe_backup, R.string.proof_restore)
            change(Icons.Rounded.Dns, "pick up a folder transfer after a disconnect or queue a file for when your drive comes back", R.string.transfer_resume, R.string.fetch_on_return)
            change(Icons.Rounded.Downloading, "see what landed in downloads, spot exact repeats and move a batch in one go", R.string.download_inbox, R.string.storage_duplicates, R.string.transfer_move_to)
            change(Icons.Rounded.Search, "search files, scans and transcripts together and jump to the match", R.string.find_drives, R.string.search_contents, R.string.search_transcripts)
            change(Icons.Rounded.PhotoCamera, "swipe through photos on a server, crop a huge jpeg or set one size limit for the whole share", R.string.cat_images, R.string.photo_crop, R.string.share_limit)
            change(Icons.Rounded.Difference, "compare both photos or pdfs before you replace anything", R.string.side_compare, R.string.cat_images)
            change(Icons.Rounded.BookmarkAdd, "give each workspace its own shelf and choose what other apps can see in the file picker", R.string.workspace_shelf, R.string.tag_picker)
            change(Icons.Rounded.Palette, "star your favorite styles and keep the launcher icon you like", R.string.interface_style, R.string.launcher_icon)
            change(Icons.Rounded.Tune, "faster folders, size and date filters and a smaller apk for all four cpus", R.string.select_pattern, R.string.properties_size, R.string.properties_modified)
            change(Icons.Rounded.DesktopWindows, "keep the original icon, use the click wheel in folders and try the new liquid glass", R.string.launcher_icon, R.string.images_original, R.string.interface_style)
          }
          if (show && release == "3.3") {
            change(Icons.Rounded.PhotoCamera, "swipe through a folder, zoom in or play a slideshow", R.string.cat_images, R.string.viewer_zoom, R.string.photo_slideshow)
            change(Icons.Rounded.Tune, "crop, flip, adjust the colors or draw on a photo and save a copy", R.string.photo_crop, R.string.photo_flip, R.string.editor_copy)
            change(Icons.Rounded.Palette, "change the theme and the app icon follows, preview it in the theme editor", R.string.interface_style, R.string.style_studio)
            change(Icons.Rounded.Dashboard, "your files build the ps2 skyline, tap a tower to see what’s taking up space", R.string.cat_storage_analysis, R.string.cat_images, R.string.cat_apks)
            change(Icons.Rounded.TouchApp, "clearer glass, more room for file names and fewer buttons on top of each other", R.string.interface_style, R.string.reduce_transparency)
            change(Icons.Rounded.Filter, "give a selection a name and use it in another folder", R.string.select_pattern, R.string.images_save_preset)
            change(Icons.Rounded.FolderCopy, "filter the differences between two folders and send just the files you want to the shelf", R.string.side_compare, R.string.shelf_title)
          }
          if (show && release == "3.2") {
            change(Icons.Rounded.MusicNote, "spin the ipod wheel as far as you want in one go", R.string.menu, R.string.queue_title)
            change(Icons.Rounded.FolderCopy, "compare two folders, pick files by pattern and move your favorite actions up", R.string.side_compare, R.string.select_pattern, R.string.menu_order)
            change(Icons.Rounded.Search, "try videos over 200 mb or photos last week, even in your offline catalog", R.string.drive_catalog, R.string.search)
            change(Icons.Rounded.Difference, "rename a file and update the playlists and pages that link to it", R.string.references, R.string.rename_title)
            change(Icons.Rounded.DesktopWindows, "find nearby servers or connect a camera over usb", R.string.remote_nearby, R.string.mtp)
            change(Icons.Rounded.FolderZip, "pack a portable vault, split large files and recover readable files from a damaged zip", R.string.archive_portable, R.string.archive_split, R.string.archive_repair)
            change(Icons.Rounded.Subtitles, "cut audio on a waveform, edit a document or protect a pdf", R.string.studio_wave, R.string.studio_sheet, R.string.studio_lock)
            change(Icons.Rounded.Filter, "merge three drafts or edit a copy of a binary file or sqlite database", R.string.merge_three, R.string.hex_viewer, R.string.sqlite_open)
            change(Icons.AutoMirrored.Rounded.Undo, "compare snapshots and save backups to a folder you choose", R.string.snapshot_title, R.string.backup_target)
          }
          if (show && release == "3.1") {
            Note(Icons.Rounded.Palette, "Windows 98 SE · Nintendo Switch · PlayStation 4 · iPod classic · Ubuntu Unity")
            change(Icons.Rounded.MusicNote, "yes the click wheel works, spin it and press the middle button", R.string.menu, R.string.queue_title)
            change(Icons.Rounded.FolderCopy, "save a folder layout, find duplicate folders or copy everything into one", R.string.templates, R.string.folder_twins, R.string.flatten_here)
            change(Icons.Rounded.Search, "unplug a drive and still search its catalog, or find a file you copied earlier", R.string.drive_catalog, R.string.clips_title)
            change(Icons.Rounded.DocumentScanner, "stitch screenshots, name scans from the text and split a pdf at a blank page", R.string.scan_tools)
            change(Icons.Rounded.Subtitles, "find similar songs, fix a playlist, convert audio or cut clips from a video", R.string.media_tools)
            change(Icons.Rounded.Difference, "fix broken links and replace text across a folder with a preview and undo", R.string.project_title, R.string.project_links)
            change(Icons.Rounded.DriveFileMove, "schedule a copy, cap its speed or copy two files at once", R.string.transfer_scheduled, R.string.transfer_limit, R.string.transfer_parallel)
            change(Icons.Rounded.Widgets, "check an apk against the installed app before you update", R.string.apk_inspector)
          }
          if (show && release == "3.0") {
            Note(Icons.Rounded.Palette, "TouchWiz S3 · Winamp Classic · Original Xbox · Android 4.4 Holo · Windows 11 · Mac OS 9 Platinum")
            change(Icons.Rounded.TouchApp, "two fingers down or ctrl+k opens quick actions from anywhere", R.string.home_actions, R.string.key_hint)
            change(Icons.AutoMirrored.Rounded.Undo, "back up a folder, see what changed and bring back a copy", R.string.time_machine, R.string.snapshot_title, R.string.version_restore)
            change(Icons.Rounded.FolderCopy, "keep a private copy in the vault or collect files on the shelf", R.string.vault_title, R.string.shelf_title)
            change(Icons.Rounded.Search, "find a photo by what’s in it or jump to a word in a saved transcript", R.string.concept_search, R.string.index_spoken)
            change(Icons.Rounded.FolderZip, "mount archives in the android picker and automate the boring copies", R.string.mount_list, R.string.automation)
            change(Icons.Rounded.Dashboard, "read books and office files, compare two drafts or fill out a pdf", R.string.document_reader, R.string.compare_files, R.string.pdf_forms)
            change(Icons.Rounded.MusicNote, "loop a section, tune the eq, edit subtitles or make a gif", R.string.sound_tools, R.string.subtitle_open, R.string.video_gif)
            change(Icons.Rounded.Filter, "split the editor, fold code or look through a git repo or sqlite database", R.string.editor_split, R.string.git_open, R.string.sqlite_open)
          }
          if (show && release == "2.9") {
            Note(Icons.Rounded.Palette, "Windows XP Luna · iOS 6 · Walkman · PlayStation 2 · HTC Sense")
            change(Icons.Rounded.Search, "find a line in a document, a song by artist or a file inside a zip",
              R.string.universal, R.string.universal_hint)
            change(Icons.Rounded.Dashboard, "save your tabs and split panes as a workspace",
              R.string.workspaces, R.string.workspace_detail)
            change(Icons.Rounded.FolderZip, "add files to a zip, rename entries or take them out",
              R.string.zip_edit, R.string.zip_hint)
            change(Icons.Rounded.Subtitles, "turn speech into text or subtitles offline",
              R.string.transcribe, R.string.speech_hint)
            change(Icons.Rounded.MusicNote, "trim a clip, pull out the audio, edit tags or fix photo details",
              R.string.video_tools, R.string.video_extract, R.string.audio_tags, R.string.meta_edit)
            change(Icons.Rounded.TouchApp, "save a set of file actions and run it again", R.string.custom_actions)
            change(Icons.Rounded.Downloading, "refresh offline copies hourly or daily on unmetered networks",
              R.string.connected_offline, R.string.offline_schedule)
          } else if (show && release == "2.8") {
            Note(Icons.Rounded.Palette, R.string.new_palm)
            Note(Icons.Rounded.SportsEsports, R.string.new_blades)
            Note(Icons.Rounded.TouchApp, R.string.new_wii_drag)
          } else if (show && release == "2.7.2") {
            Note(Icons.Rounded.SportsEsports, "Wii Menu → The Homebrew Channel → " + stringResource(R.string.batch_start))
            Note(Icons.Rounded.BookmarkAdd, stringResource(R.string.action_add_bookmark) + " · " + stringResource(R.string.home_customize))
            Note(Icons.Rounded.MusicNote, R.string.new_theme_music)
          } else if (show && release == "2.7.1") {
            Note(Icons.Rounded.MusicNote, R.string.new_music)
            Note(Icons.Rounded.Palette, R.string.new_previews)
          } else if (show && release == "2.7") {
            Note(Icons.Rounded.SportsEsports, R.string.new_consoles)
            Note(Icons.Rounded.TouchApp, R.string.new_commands)
            Note(Icons.AutoMirrored.Rounded.Undo, R.string.new_progress)
            Note(Icons.Rounded.FolderCopy, R.string.new_workspace_drives)
            Note(Icons.Rounded.Widgets, R.string.new_portable)
          } else if (show && release == "2.6.1") {
            Note(Icons.Rounded.DesktopWindows, R.string.new_aqua)
          } else if (show && release == "2.6") {
            Note(Icons.Rounded.DesktopWindows, "Aqua · Cover Flow")
            Note(Icons.Rounded.FolderCopy, R.string.skip_identical_hint)
            Note(Icons.AutoMirrored.Rounded.Undo, R.string.undo_replaced)
            Note(Icons.Rounded.DriveFileMove, stringResource(R.string.batch_title) + " · " + stringResource(R.string.images_presets))
            Note(Icons.Rounded.PictureAsPdf, "PDF · " + stringResource(R.string.action_open_with) + " · " + stringResource(R.string.editor_copy))
            Note(Icons.Rounded.MusicNote, "M4A · AAC Main · ALAC")
          } else if (show && release == "2.5.1") {
            Note(Icons.Rounded.Palette, R.string.new_styles)
            Note(Icons.Rounded.MusicNote, R.string.new_mini)
            Note(Icons.Rounded.Lyrics, R.string.new_backing)
          } else if (show && release == "2.5") {
            Note(Icons.Rounded.SportsEsports, R.string.new_xmb)
            Note(Icons.Rounded.FolderCopy, R.string.new_device_copy)
            Note(Icons.Rounded.FolderZip, R.string.new_zip_preview)
            Note(Icons.Rounded.Subtitles, R.string.new_companions)
            Note(Icons.Rounded.Difference, R.string.new_compare)
          } else if (show && release == "2.4") {
            Note(Icons.Rounded.DesktopWindows, R.string.new_aero)
            Note(Icons.Rounded.FolderCopy, R.string.new_transfer)
          } else if (show && release == "2.3") {
            Note(Icons.Rounded.Dashboard, R.string.new_metro)
            Note(Icons.Rounded.FolderCopy, R.string.new_clipboard)
            Note(Icons.Rounded.Image, R.string.new_gallery)
            Note(Icons.Rounded.Downloading, R.string.new_resume)
          } else if (show && release == "2.2") {
            Note(Icons.Rounded.Widgets, R.string.new_dot)
            Note(Icons.Rounded.Search, R.string.new_folders)
            Note(Icons.Rounded.Image, R.string.new_images)
            Note(Icons.Rounded.PictureAsPdf, R.string.new_reader)
          } else if (show && release == "2.1") {
            Note(Icons.Rounded.PictureAsPdf, R.string.new_pdf)
            Note(Icons.Rounded.Draw, R.string.new_markup)
            Note(Icons.Rounded.CleaningServices, R.string.new_cleanup)
          } else if (show && release == "2.0") {
            Note(Icons.Rounded.Search, R.string.new_find)
            Note(Icons.Rounded.FolderCopy, R.string.new_verify)
            Note(Icons.Rounded.DocumentScanner, R.string.new_scan)
            Note(Icons.Rounded.Downloading, R.string.new_arrivals)
            Note(Icons.Rounded.Dns, R.string.new_drives)
            Note(Icons.Rounded.Sell, R.string.new_picker)
          } else if (show && release == "1.9") {
            Note(Icons.Rounded.Downloading, R.string.new_packs)
            Note(Icons.Rounded.Language, R.string.new_language)
          } else if (show) for ((icon, note) in previous) Note(icon, note)
        }
      }
    },
    dismissButton = {
      TextButton({ languages = true }, Modifier.crystal()) { Text(stringResource(R.string.ocr_packs)) }
    },
    confirmButton = {
      ActionButton(close) { Text(stringResource(R.string.review_done)) }
    },
  )
  if (languages) OcrLanguages(close)
}

@Composable
private fun Note(icon: ImageVector, note: Int) = Note(icon, stringResource(note))

@Composable
private fun Note(icon: ImageVector, note: String) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    if (LocalAqua.current && icon == Icons.Rounded.DesktopWindows) AquaIcon("appearance", Modifier.size(28.dp))
    else Icon(icon, null, Modifier.padding(top = 2.dp))
    Text(note, style = MaterialTheme.typography.bodyMedium)
  }
}
