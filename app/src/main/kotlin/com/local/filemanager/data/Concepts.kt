package com.local.filemanager.data

import android.content.Context
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import android.graphics.Bitmap
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import com.local.filemanager.transfer.TransferService
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.*
import java.text.Normalizer
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val pictures = setOf("jpg", "jpeg", "webp", "heic", "heif", "png", "bmp", "avif")
private val documents = setOf("txt", "md", "log", "csv", "tsv", "json", "html", "htm", "xml", "rst", "srt",
  "kt", "java", "py", "js", "ts", "c", "rs", "cpp", "css", "yaml", "yml", "pdf")
private val accents = Regex("\\p{M}+")
private val token = Regex("[\\p{L}\\p{N}]{1,44}")
private val fillers = setOf("of", "an", "the", "with", "and", "for", "my", "de", "la", "cu", "un", "una",
  "din", "in", "on", "to", "at", "am", "is", "by", "or", "und", "du", "di", "le", "des", "las", "los")

private fun words(source: String): Sequence<String> {
  val base = Normalizer.normalize(source.lowercase(), Normalizer.Form.NFD).replace(accents, "")
  return token.findAll(base).map { it.value }.filterNot { it in fillers || (it.length == 1 && it[0].code < 128) }
}

private val meanings by lazy {
  val terms = listOf(
    "dog dogs pup puppy puppies canine caine caini catel hund perro chien cane cachorro собака 狗 犬 개 كلب",
    "cat cats feline kitten kittens pisica pisici motan katze gato chat gatto кошка 猫 고양이 قط",
    "animal animals pet pets mammal fauna animale tier mascota الحيوان",
    "bird birds parrot duck pasare pasari vogel pajaro oiseau passaro птица 鳥",
    "fish seafood peste fisch pescado poisson peixe рыба 鱼",
    "car cars auto automobile vehicle wheel masina masini coche voiture carro macchina автомобиль 汽车 車 سيارة",
    "bus autobus coach autobuz autocar",
    "motorcycle motorbike bike motor motocicleta moto motorrad",
    "bicycle cycling cycle bicicleta biciclete fahrrad velo bicicletta fiets",
    "train railway rail station tren bahn gare zug поезд",
    "airplane aircraft flight aviation airport plane avion zbor aeroport flug flugzeug vuelo voo aereo 飛行機",
    "boat ship yacht sailing barca vapor schiff barco bateau nava",
    "travel trip journey vacation holiday tourism tourist calatorie excursie vacanta reise viaje vacances ferias viaggio",
    "beach sea ocean coast seaside sand surf shore plaja mare strand playa plage praia spiaggia море 海",
    "water river lake pond waterfall apa lac rau wasser fluss agua lago eau riviere fiume",
    "mountain mountains hill peak hiking munte munti berg montana montagne montanha montagna горы 山",
    "snow winter skiing ice zapada iarna schnee nieve neige neve снег 雪",
    "sunset sunrise dusk dawn horizon apus rasarit sonnenuntergang atardecer coucher tramonto",
    "sky cloud clouds blue daytime cer nori himmel cielo ciel ceu небо 空",
    "night moon stars galaxy space noapte luna stele nacht noche nuit noite notte ночь 月",
    "tree trees forest vegetation woods copac padure arbori baum wald arbol bosque foret arvore albero лес 森",
    "flower flowers plant garden floral floare flori gradina pflanze blumen flores fleur fiori 花",
    "landscape nature scenery outdoors wildlife natura peisaj natur naturaleza paisaje paysage paisagem",
    "people person human face portrait selfie smile man woman oameni persoane fata portret mensch persona visage pessoa 人",
    "family baby child kids children familie copil copii copilasi bebelus kind kinder bebe enfants bambini familia",
    "wedding marriage bride groom nunta mireasa hochzeit boda mariage casamento matrimonio",
    "birthday cake party celebration tort aniversare petrecere geburtstag cumpleanos anniversaire festa",
    "food meal dish dinner lunch breakfast cuisine restaurant mancare masa cina essen comida nourriture cibo 食物",
    "drink coffee tea beer cocktail cafe cafea ceai bere kaffee bier cafe the caffe",
    "fruit apple orange banana vegetable fructe mar portocala legume obst fruta frutta",
    "building house architecture home interior room cladire casa acasa camera haus maison edificio дом 房子",
    "city skyline street town road oras strada drum stadt ciudad rue ville citta cidade город",
    "phone smartphone mobile telephone telefon handy telefono telemovel 手机",
    "computer laptop keyboard desktop monitor pc calculator tastatura ordinateur computadora notebook",
    "screenshot screen capture display captura ecran pantalla bildschirm ecran captura schermo",
    "music guitar concert song band musical instrument muzica chitara cantec musik musica musique 音楽",
    "sport sports ball soccer football tennis football stadium fotbal minge fussball futbol calcio",
    "receipt invoice payment bill purchase paid fact invoice factura bon chitanta plata rechnung recibo paiement pagamento fattura",
    "money finance bank account transaction balance bani cont banca sold tranzactie konto geld cuenta dinero compte argent",
    "tax taxes fiscal vat tva taxe impozit steuer impuestos impots imposto",
    "contract agreement legal terms signature acord semnatura juridic vertrag contrato contrat contratto",
    "passport identity visa id license driving pasaport identitate permis buletin ausweis pasaporte passeport identidade",
    "ticket boarding booking hotel reservation itinerary bilet cazare rezervare buchung billete billet ingresso",
    "job cv resume career employment hiring work munca angajare serviciu arbeit empleo emploi lavoro",
    "meeting minutes agenda team schedule appointment sedinta intalnire program echipa termin reunion equipe",
    "shopping order delivery shipping package courier tracking shop comanda livrare colet curier bestellung pedido commande",
    "recipe recipes ingredients cooking kitchen cook reteta ingrediente mancare bucatarie rezept receta recette ricetta",
    "school study student exam lesson course homework university scoala examen curs tema schule universidad ecole",
    "health medical doctor hospital medicine prescription sanatate medic spital reteta gesundheit medico sante hopital",
    "error problem exception crash bug debug issue eroare problema exceptie jurnal fehler erreur erro",
    "software code program programming source function developer cod sursa functie programare codigo logiciel",
    "notes notebook memo journal diary notite jurnal notiz notas appunti",
  )
  buildMap<String, Int> { terms.forEachIndexed { index, group -> words(group).forEach { putIfAbsent(it, index + 1) } } }
}

// a specific name can match a broader search without making every species a synonym
private val subjects by lazy {
  buildMap {
    fun group(topic: String, examples: String) {
      for (word in words(examples)) {
        put(word, topic)
        val plural = when {
          word.endsWith("y") && word.length > 1 && word[word.length - 2] !in "aeiou" -> word.dropLast(1) + "ies"
          word.endsWith("ch") || word.endsWith("sh") || word.endsWith("s") -> word + "es"
          else -> word + "s"
        }
        put(plural, topic)
      }
    }
    group("flower", "blossom bloom bouquet rose tulip lily orchid sunflower poppy daisy marigold lavender daffodil " +
      "azalea dandelion peony petunia carnation hydrangea hibiscus magnolia lotus iris chrysanthemum")
    group("landscape", "valley meadow hill mountain cliff summit canyon ravine glacier volcano waterfall field prairie")
    group("beach", "shore seashore coastline dune")
    group("tree", "woodland forest pine birch maple oak palm fir redwood spruce willow")
    group("bird", "sparrow eagle hawk pigeon duck seagull parrot robin owl hummingbird swan flamingo")
    group("dog", "retriever labrador terrier shepherd dachshund corgi beagle collie poodle husky spaniel puppy")
    group("cat", "tabby kitten persian siamese")
    group("food", "pizza burger sandwich sushi bread pasta dessert salad soup pastry pancake taco")
    group("building", "cathedral church museum castle monument tower courthouse palace skyscraper temple bridge")
    group("car", "sedan taxi minivan pickup convertible suv automobile")
    group("music", "violin piano trumpet saxophone ukulele cello drum guitar")
    group("travel", "itinerary boarding airport luggage suitcase")
  }
}

private const val limit = 10000
private val indexing = Mutex()

@androidx.annotation.Keep
private object PhotoModel {
  init { System.loadLibrary("photo") }

  external fun open(model: ByteBuffer, info: FloatArray): Long
  external fun classify(engine: Long, input: ByteBuffer, output: ByteBuffer): Boolean
  external fun release(engine: Long)
}

private class Labeler(private val context: Context) : Closeable {
  private fun buffer(bytes: Int) = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
  private fun lines(name: String) = context.assets.open(name).bufferedReader().use { it.readLines() }
  private val labels = lines("photo.labels")
  @androidx.annotation.Keep private val model = context.assets.open("photo.model").use { it.readBytes() }.let { bytes ->
    buffer(bytes.size).apply { put(bytes); rewind() }
  }
  private val info = FloatArray(4)
  private val engine = PhotoModel.open(model, info).also {
    check(it != 0L)
    if (info[1].toInt() != labels.size) {
      PhotoModel.release(it)
      error("unexpected photo label count")
    }
  }
  private val side = info[0].toInt()
  private val zero = info[2].toInt()
  private val scale = info[3]
  private val pixels = IntArray(side * side)
  private val input = buffer(pixels.size * 3)
  private val output = buffer(labels.size)

  fun classify(image: Bitmap, name: String): String {
    val scaled = Bitmap.createScaledBitmap(image, side, side, true)
    try { scaled.getPixels(pixels, 0, side, 0, 0, side, side) }
    finally { if (scaled !== image) scaled.recycle() }
    input.rewind()
    for (pixel in pixels) {
      input.put((pixel shr 16).toByte())
      input.put((pixel shr 8).toByte())
      input.put(pixel.toByte())
    }
    input.rewind()
    output.rewind()
    check(PhotoModel.classify(engine, input, output))
    val logits = DoubleArray(labels.size) { ((output.get(it).toInt() and 255) - zero) * scale.toDouble() }
    val top = logits.max()
    val total = logits.sumOf { exp(it - top) }
    val terms = words(name).mapNotNull { subjects[it] }.toCollection(linkedSetOf())
    val threshold = if (terms.isEmpty()) .24 else .85
    val hits = (1 until labels.size).filter { exp(logits[it] - top) >= threshold * total }
      .sortedByDescending { logits[it] }.take(2)
    for (index in hits) {
      terms.add(labels[index].substringBefore(','))
      when (index) {
        in 152..269 -> terms.add("dog")
        in 282..286 -> terms.add("cat")
        in 8..25, in 81..101, in 128..147 -> terms.add("bird")
        971, 973, 980 -> terms.add("mountain")
        976 -> terms.add("lake")
        979 -> terms.add("beach")
        985, 986, 987 -> terms.add("flower")
      }
    }
    return terms.joinToString(" · ")
  }

  override fun close() = PhotoModel.release(engine)
}

private fun Bitmap.palette(): Int {
  val counts = IntArray(9)
  val hsv = FloatArray(3)
  for (y in 0 until height step maxOf(1, height / 40)) {
    for (x in 0 until width step maxOf(1, width / 40)) {
      val pixel = getPixel(x, y)
      if (pixel ushr 24 < 128) continue
      android.graphics.Color.colorToHSV(pixel, hsv)
      val slot = when {
        hsv[2] < .16f -> 0
        hsv[1] < .19f -> 1
        hsv[0] < 15 || hsv[0] >= 344 -> 2
        hsv[0] < 42 -> 3
        hsv[0] < 68 -> 4
        hsv[0] < 165 -> 5
        hsv[0] < 255 -> 6
        hsv[0] < 302 -> 7
        else -> 8
      }
      counts[slot]++
    }
  }
  val ratio = when {
    width > height * 1.08 -> 10
    height > width * 1.08 -> 11
    else -> 9
  }
  var mask = 1 shl ratio
  val total = counts.sum()
  for (i in counts.indices.sortedByDescending { counts[it] }.take(2))
    if (counts[i] * 6 >= total && counts[i] != 0) mask = mask or (1 shl i)
  return mask
}

internal class Topic(
  val path: String, val size: Long, val modified: Long, val changed: Long, val inode: Long,
  val labels: String, val tokens: IntArray, val vector: ByteArray, val palette: Int,
) {
  val name get() = path.substringAfterLast('/')
  fun current(): Boolean = runCatching {
    val stat = Os.lstat(path)
    OsConstants.S_ISREG(stat.st_mode) && stat.st_size == size && stat.st_mtime == modified &&
      stat.st_ctime == changed && stat.st_ino == inode && File(path).canonicalPath == path
  }.getOrDefault(false)
}

internal class Concepts(val folder: String, val rows: List<Topic>, val skipped: Boolean, val truncated: Boolean,
  private val vocabulary: Vocabulary, private val settings: SettingsStore) {
  suspend fun search(query: String, mask: Int = 0): List<Topic> {
    val job = currentCoroutineContext()
    val filters = words(query).distinct().take(10).toList()
    if (filters.isEmpty() && mask == 0) return emptyList()
    val vector = vocabulary.average(filters.asSequence())
    val fuzzy = filters.all { it.length > 2 && it.none(Char::isDigit) }
    return rows.asSequence().mapNotNull { row ->
      job.ensureActive()
      if (row.palette and mask != mask || settings.omitted(row.path)) return@mapNotNull null
      if (filters.isEmpty()) return@mapNotNull row to 1f
      val text = row.name.lowercase()
      var points = 0
      var missing = false
      for (word in filters) {
        points += when {
          text.contains(word) -> 12
          row.tokens.binarySearch(word.hashCode() and Int.MAX_VALUE) >= 0 -> 9
          meanings[word]?.let { row.tokens.binarySearch(-it) >= 0 } == true -> 5
          else -> { missing = true; 0 }
        }
      }
      val similarity = if (fuzzy) Vocabulary.similarity(row.vector, vector) else 0f
      if (missing && similarity < .59f) return@mapNotNull null
      row to (if (missing) similarity else 1 + points.toFloat() / filters.size + similarity * .25f)
    }.sortedByDescending { it.second }.map { it.first }.filter { job.ensureActive(); it.current() }.take(100).toList()
  }
}

private fun File.text(context: Context): String {
  if (extension.equals("pdf", true)) {
    if (length() > 8 * 1024 * 1024) return ""
    PDFBoxResourceLoader.init(context)
    val storage = MemoryUsageSetting.setupMixed(2L * 1024 * 1024).setTempDir(context.cacheDir)
    return PDDocument.load(this, storage).use { doc ->
      if (doc.isEncrypted || !doc.currentAccessPermission.canExtractContent()) "" else
        PDFTextStripper().apply { endPage = 3 }.getText(doc).take(32768)
    }
  }
  val bytes = ByteArray(32768)
  val count = inputStream().use { it.read(bytes) }
  return if (count < 1) "" else String(bytes, 0, count, Charsets.UTF_8).takeUnless { '\u0000' in it }.orEmpty()
}

private const val model = "4435e68d0cf8b869:b8aaeb5630c62626:2"

internal class ConceptIndex(private val context: Context) {
  private val language by lazy { Vocabulary(context) }
  private val store = AtomicFile(File(context.noBackupFilesDir, "topics.bin"))
  private val root = FileRepository(context).root
  private val settings = SettingsStore.get(context)

  private fun allowed(dir: File) = dir != root && dir.startsWith(root) && dir.canonicalFile == dir &&
    !settings.omitted(dir.path) && "/." !in dir.path && !Trash.reserved(dir.path) && !FileOperations.staging(dir.path)

  suspend fun clear() = indexing.withLock { store.delete() }

  suspend fun load(): Concepts? = indexing.withLock {
    try {
      DataInputStream(store.openRead().buffered()).use { input ->
        val format = input.readInt()
        check(format in 2..4)
        val current = format >= 4 && input.readUTF() == model
        val folder = File(input.readUTF())
        check(allowed(folder) && folder.isDirectory)
        val skipped = input.readBoolean()
        val truncated = input.readBoolean()
        val count = input.readInt().also { check(it in 0..limit) }
        val rows = List(count) {
          val path = input.readUTF()
          check(File(path).startsWith(folder))
          Topic(path, input.readLong(), input.readLong(), input.readLong(), input.readLong(), input.readUTF(),
            IntArray(input.readInt().also { check(it in 0..384) }) { input.readInt() },
            ByteArray(Vocabulary.width).also(input::readFully), if (format >= 3) input.readInt() else 0)
        }
        val compatible = if (current) rows else rows.filter { File(it.path).extension.lowercase() in documents }
        Concepts(folder.path, compatible, skipped || compatible.size != count, truncated, language, settings)
      }
    } catch (_: IOException) { null } catch (_: IllegalStateException) { null }
  }

  private fun save(index: Concepts) {
    val file = store.startWrite()
    try {
      val out = DataOutputStream(file.buffered())
      out.writeInt(4)
      out.writeUTF(model)
      out.writeUTF(index.folder)
      out.writeBoolean(index.skipped)
      out.writeBoolean(index.truncated)
      out.writeInt(index.rows.size)
      for (row in index.rows) {
        out.writeUTF(row.path)
        out.writeLong(row.size)
        out.writeLong(row.modified)
        out.writeLong(row.changed)
        out.writeLong(row.inode)
        out.writeUTF(row.labels)
        out.writeInt(row.tokens.size)
        row.tokens.forEach(out::writeInt)
        out.write(row.vector)
        out.writeInt(row.palette)
      }
      out.flush()
      store.finishWrite(file)
    } catch (error: Throwable) {
      store.failWrite(file)
      throw error
    }
  }

  suspend fun build(path: String, previous: Concepts?, progress: (Int) -> Unit): Concepts = indexing.withLock {
    val job = currentCoroutineContext()
    val folder = File(path)
    check(folder.isDirectory && allowed(folder) && folder.canRead())
    val classifier = lazy {
      try { Labeler(context) } catch (_: LinkageError) { null } catch (_: Exception) { null }
    }
    val cache = previous?.takeIf { it.folder == path }?.rows?.associateBy { it.path }.orEmpty()
    val rows = ArrayList<Topic>()
    var skipped = false
    var truncated = false
    try {
      val candidates = folder.walkTopDown().maxDepth(64).onEnter { dir ->
        job.ensureActive()
        runCatching { allowed(dir) }.getOrDefault(false)
      }.onFail { _, _ -> skipped = true }
      for (file in candidates) {
        job.ensureActive()
        if (file.name.startsWith('.') || !file.isFile) continue
        if (rows.size >= limit) { truncated = true; break }
        val ext = file.extension.lowercase()
        val image = ext in pictures || ext in rawExtensions
        if (!image && ext !in documents) continue
        if (rows.size % 8 == 0) progress(rows.size)
        try {
          if (!allowed(file) || TransferService.inUse(file.path)) { skipped = true; continue }
          val cached = cache[file.path]
          if (cached != null && (!image || cached.palette != 0) && cached.current()) { rows.add(cached); continue }
          val stat = Os.lstat(file.path)
          var palette = 0
          val labels = if (!image) "" else withContext(ThumbnailLoader.workers) {
            val bitmap = ThumbnailLoader.image(file, 448)
            try {
              palette = bitmap.palette()
              checkNotNull(classifier.value).classify(bitmap, file.nameWithoutExtension)
            } finally { bitmap.recycle() }
          }
          val body = if (image) labels else file.text(context)
          val terms = linkedSetOf<Int>()
          for (word in words(file.name + " " + body)) {
            if (terms.size < 256) terms.add(word.hashCode() and Int.MAX_VALUE)
            meanings[word]?.let { terms.add(-it) }
          }
          val row = Topic(file.path, stat.st_size, stat.st_mtime, stat.st_ctime, stat.st_ino,
            labels, terms.sorted().toIntArray(), language.average(words(file.nameWithoutExtension + " " + body)), palette)
          if (row.current()) rows.add(row) else skipped = true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { skipped = true }
      }
      job.ensureActive()
      val result = Concepts(path, rows, skipped, truncated, language, settings)
      save(result)
      result
    } finally { if (classifier.isInitialized()) classifier.value?.close() }
  }
}
