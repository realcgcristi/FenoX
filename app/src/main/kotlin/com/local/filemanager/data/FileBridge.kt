package com.local.filemanager.data

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants.*
import android.system.StructStat
import com.topjohnwu.superuser.ipc.RootService
import java.io.File
import org.json.JSONArray
import kotlin.system.exitProcess

class FileRoot : RootService() {
  override fun onBind(intent: Intent) = FileBridge()
}

private fun StructStat.identity() = "$st_dev:$st_ino:$st_ctime:$st_uid:$st_gid:$st_mode:$st_size:$st_mtime"

class FileBridge : IBrowser.Stub() {
  override fun destroy() { exitProcess(0) }

  override fun children(directory: String, first: Int): String {
    val root = File(directory)
    require(root.isAbsolute && root.canonicalFile == root && first >= 0)
    val names = root.list()?.sorted() ?: throw IllegalStateException()
    val result = JSONArray()
    for (i in first until minOf(first + 96, names.size)) {
      val file = File(root, names[i])
      val s = runCatching { Os.lstat(file.path) }.getOrNull() ?: continue
      result.put(JSONArray().put(file.name).put(s.identity()).put(s.st_mode and 511).put(s.st_uid)
        .put(s.st_gid).put(s.st_size).put(S_ISDIR(s.st_mode)).put(S_ISREG(s.st_mode)))
    }
    return JSONArray().put(names.size).put(result).toString()
  }

  private fun open(path: String, identity: String): ParcelFileDescriptor {
    require(path.startsWith('/') && File(path).canonicalPath == path)
    val close = if (android.os.Build.VERSION.SDK_INT >= 27) O_CLOEXEC else 0
    val fd = Os.open(path, O_RDONLY or close or O_NOFOLLOW or O_NONBLOCK, 0)
    try {
      val stat = Os.fstat(fd)
      check(stat.identity() == identity && (S_ISDIR(stat.st_mode) || S_ISREG(stat.st_mode)))
      return ParcelFileDescriptor.dup(fd)
    } finally { Os.close(fd) }
  }

  override fun read(path: String, identity: String): ParcelFileDescriptor {
    check(S_ISREG(Os.lstat(path).st_mode))
    return open(path, identity)
  }

  override fun change(path: String, identity: String, owner: Int, group: Int, mode: Int) {
    require(owner >= 0 && group >= 0 && mode in 0..511)
    open(path, identity).use {
      val fd = it.fileDescriptor
      val stat = Os.fstat(fd)
      require(stat.st_mode and 3584 == 0)
      if (stat.st_uid != owner || stat.st_gid != group) Os.fchown(fd, owner, group)
      if (mode != (stat.st_mode and 511)) Os.fchmod(fd, mode)
    }
  }
}
