package com.local.filemanager.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.jcraft.jsch.HostKey
import com.local.filemanager.transfer.serial
import com.local.filemanager.transfer.RemoteCopies
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

internal object Offline {
  class Limit : java.io.IOException()
  class Space : java.io.IOException()

  fun denied(context: Context) = Build.VERSION.SDK_INT >= 37 &&
    context.checkSelfPermission(android.Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED

  fun local(address: String): Boolean {
    if (address.startsWith("cloud:", true)) return false
    val host = android.net.Uri.parse(address).host?.lowercase()?.trim('[', ']') ?: return false
    return host.endsWith(".local") || '.' !in host && ':' !in host ||
      host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("169.254.") ||
      host.startsWith("172.") && (host.substringAfter('.').substringBefore('.').toIntOrNull() ?: 0) in 16..31 ||
      ':' in host && (host.startsWith("fc") || host.startsWith("fd") || host.startsWith("fe80:"))
  }

  suspend fun refresh(context: Context, place: ConnectedPlace): Boolean {
    var retry = false
    val reason = when {
      place.server && place.owner.isEmpty() -> "account"
      place.server && place.login.isEmpty() -> "login"
      place.server && denied(context) && local(place.address) -> "network"
      else -> try {
        ConnectedPlaces.refresh(context, place, source(place), background = true) { _, _ -> }
        return false
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        retry = RemoteCopies.transient(error)
        when {
          error is Limit -> "limit"
          error is Space -> "space"
          !place.server -> "provider"
          error is RemoteError && error.status in listOf(401, 403, 530) -> "login"
          retry -> "connection"
          else -> ""
        }
      }
    }
    synchronized(ConnectedPlaces) {
      if (ConnectedPlaces.all(context).any { it == place })
        ConnectedPlaces.save(context, place.copy(failed = true, reason = reason), expected = place)
    }
    return retry
  }

  private const val alias = "fenox.offline"
  private const val store = "AndroidKeyStore"

  @Synchronized
  private fun key(): SecretKey {
    val keys = KeyStore.getInstance(store).apply { load(null) }
    (keys.getKey(alias, null) as? SecretKey)?.let { return it }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, store)
    generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256).build())
    return generator.generateKey()
  }

  private fun binding(place: ConnectedPlace) = JSONArray().put(place.id).put(place.address)
    .put(JSONArray(place.path)).toString().toByteArray()

  fun seal(place: ConnectedPlace, username: String, password: String, trusted: HostKey?, identity: ByteArray?,
    region: String, cloudScope: String? = null, folder: String = ""): String {
    val bytes = JSONArray().put(username).put(password).put(trusted?.host.orEmpty()).put(trusted?.key.orEmpty())
      .put(identity?.let { Base64.encodeToString(it, Base64.NO_WRAP) }.orEmpty()).put(region)
      .put(cloudScope.orEmpty()).put(folder).toString().toByteArray()
    return protect(binding(place), bytes)
  }

  fun protect(scope: ByteArray, bytes: ByteArray): String {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key())
    cipher.updateAAD(scope)
    return try {
      check(cipher.iv.size == 12)
      Base64.encodeToString(cipher.iv + cipher.doFinal(bytes), Base64.NO_WRAP)
    } finally {
      bytes.fill(0)
    }
  }

  fun unseal(scope: ByteArray, value: String): ByteArray {
    val sealed = Base64.decode(value, Base64.NO_WRAP)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, 12))
    cipher.updateAAD(scope)
    return cipher.doFinal(sealed, 12, sealed.size - 12)
  }

  fun source(place: ConnectedPlace): Location {
    if (!place.server) return place.device()
    val bytes = unseal(binding(place), place.login)
    return try {
      val fields = JSONArray(bytes.toString(Charsets.UTF_8))
      val host = fields.getString(2).takeIf { it.isNotEmpty() }?.let {
        HostKey(it, Base64.decode(fields.getString(3), Base64.DEFAULT))
      }
      val privateKey = fields.optString(4).takeIf { it.isNotEmpty() }?.let { Base64.decode(it, Base64.NO_WRAP) }
      val client = Remote(place.address, fields.getString(0), fields.getString(1), host, privateKey, fields.optString(5),
        fields.optString(6).takeIf { it.isNotBlank() })
      check(place.owner.isEmpty() || place.owner == client.account.serial())
      client.bind(place.path, fields.optString(7))
      Location.Server(client, place.path, false)
    } finally {
      bytes.fill(0)
    }
  }

  fun schedule(context: Context, place: ConnectedPlace) {
    val manager = WorkManager.getInstance(context)
    val name = "offline-" + place.id
    if (place.hours == 0) {
      manager.cancelUniqueWork(name).result.get()
      return
    }
    val request = PeriodicWorkRequestBuilder<OfflineWorker>(place.hours.toLong(), TimeUnit.HOURS)
      .setInitialDelay(place.hours.toLong(), TimeUnit.HOURS)
      .setInputData(workDataOf("id" to place.id))
      .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED)
        .setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build())
      .build()
    manager.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request).result.get()
  }
}

class OfflineWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    val context = applicationContext
    val id = inputData.getString("id")
    val place = ConnectedPlaces.all(context).firstOrNull { it.id == id && it.hours > 0 && it.pinned }
      ?: return@withContext Result.success()
    if (Offline.refresh(context, place) && runAttemptCount < 2) Result.retry() else Result.success()
  }
}
