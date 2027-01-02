package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.mtp.MtpConstants
import android.mtp.MtpDevice
import android.mtp.MtpObjectInfo
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

@Composable
internal fun Portable(close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val usb = remember { app.getSystemService(UsbManager::class.java) }
  val action = app.packageName + ".MTP"
  var serial by remember { mutableIntStateOf(0) }
  var device by remember { mutableStateOf<UsbDevice?>(null) }
  var pending by remember { mutableStateOf<UsbDevice?>(null) }
  var status by remember { mutableIntStateOf(0) }
  val camera = remember(device) { device?.let { MtpDevice(it) } }
  val stack = remember(camera) { mutableStateListOf<Pair<Int, String>>() }
  var storage by remember(camera) { mutableIntStateOf(0) }
  var item by remember(camera) { mutableStateOf<MtpObjectInfo?>(null) }
  var ready by remember(camera) { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  val lock = remember { Any() }
  var busy by remember { mutableStateOf(false) }
  val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
    val file = item
    item = null
    if (uri != null && (camera == null || file == null)) status = R.string.export_incomplete
    if (camera != null && file != null && uri != null) scope.launch {
      busy = true
      try {
        withContext(Dispatchers.IO) {
          val size = synchronized(lock) {
            val actual = checkNotNull(camera.getObjectInfo(file.objectHandle))
            check(actual.name == file.name && actual.storageId == file.storageId &&
              actual.dateModified == file.dateModified && actual.compressedSizeLong == file.compressedSizeLong)
            ensureActive()
            requireNotNull(app.contentResolver.openFileDescriptor(uri, "wt")).use { out ->
              check(camera.importFile(file.objectHandle, out))
            }
            file.compressedSizeLong
          }
          app.contentResolver.confirmExport(uri, size, coroutineContext)
        }
        status = R.string.review_done
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { status = R.string.export_incomplete }
      finally { busy = false }
    }
  }
  DisposableEffect(app) {
    val receiver = object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) {
        serial++
        if (intent.action == action) {
          val next = pending
          pending = null
          if (next != null && usb?.hasPermission(next) == true) device = next else status = R.string.paste_error_permission
        }
        if (usb?.deviceList?.containsKey(device?.deviceName) != true) device = null
      }
    }
    val filter = IntentFilter(action).apply {
      addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
      addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
    }
    ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    onDispose { app.unregisterReceiver(receiver) }
  }
  DisposableEffect(camera) {
    onDispose {
      if (camera != null) CoroutineScope(Dispatchers.IO).launch { synchronized(lock) { camera.close() } }
    }
  }
  fun back() {
    status = 0
    when {
      stack.isNotEmpty() -> stack.removeAt(stack.lastIndex)
      storage != 0 -> storage = 0
      device != null -> device = null
      else -> close()
    }
  }
  BrowserSheet("MTP", ::back) {
    if (status != 0) Detail(stringResource(status))
    if (camera == null) {
      val attached = remember(serial) {
        usb?.deviceList?.values.orEmpty().filter { d ->
          (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE ||
            d.getInterface(it).name?.contains("mtp", true) == true }
        }
      }
      if (attached.isEmpty()) Detail(stringResource(R.string.mtp_empty))
      for (d in attached) {
        PearlButton({
          status = 0
          if (usb?.hasPermission(d) == true) device = d
          else {
            pending = d
            val reply = PendingIntent.getBroadcast(app, d.deviceId, Intent(action).setPackage(app.packageName),
              PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            usb?.requestPermission(d, reply)
          }
        }, Modifier.fillMaxWidth()) { Text(d.productName ?: d.deviceName) }
      }
      Option(R.string.refresh, Icons.Rounded.Refresh) { serial++ }
    } else {
      val parent = stack.lastOrNull()?.first ?: -1
      val drive = storage
      var folders by remember(camera) { mutableStateOf(emptyList<Pair<Int, String>>()) }
      var files by remember(camera, drive, parent) { mutableStateOf<List<MtpObjectInfo>?>(null) }
      var partial by remember(camera, drive, parent) { mutableStateOf(false) }
      var reload by remember(camera) { mutableIntStateOf(0) }
      LaunchedEffect(camera, drive, parent, reload) {
        partial = false
        files = null
        try {
          withContext(Dispatchers.IO) {
            synchronized(lock) {
              ensureActive()
              if (!ready) {
                val link = requireNotNull(usb?.openDevice(device))
                if (!camera.open(link)) { link.close(); error("MTP") }
                ready = true
              }
              if (drive == 0) {
                folders = requireNotNull(camera.storageIds).map { id ->
                  id to (camera.getStorageInfo(id)?.description ?: id.toString())
                }
                files = emptyList()
              } else {
                val handles = requireNotNull(camera.getObjectHandles(drive, 0, parent))
                val listed = handles.asSequence().mapNotNull { id -> ensureActive(); camera.getObjectInfo(id) }.toList()
                partial = listed.size != handles.size
                files = listed.sortedBy { it.name.lowercase() }
              }
            }
          }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { partial = true; files = emptyList() }
      }
      Text((listOfNotNull(device?.productName) + stack.map { it.second }).joinToString(" / "))
      if (partial) {
        Detail(stringResource(R.string.skip_unreadable))
        Option(R.string.refresh, Icons.Rounded.Refresh) { reload++ }
      }
      if (files == null || busy) LoadingBar(Modifier.fillMaxWidth())
      else if (drive == 0) for ((id, name) in folders) {
        Text(name, Modifier.fillMaxWidth().clickable { storage = id }.padding(16.dp))
      } else {
        if (!partial && files.isNullOrEmpty()) Detail(stringResource(R.string.empty_folder))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
          items(files.orEmpty()) { entry ->
            val folder = entry.format == MtpConstants.FORMAT_ASSOCIATION
            Text(entry.name + (if (folder) "/" else ""), Modifier.fillMaxWidth().clickable {
              status = 0
              if (folder) stack.add(entry.objectHandle to entry.name)
              else { item = entry; save.launch(entry.name.substringAfterLast('/')) }
            }.padding(14.dp))
          }
        }
      }
      Option(R.string.navigate_up, Icons.Rounded.ArrowUpward, ::back)
    }
  }
}
