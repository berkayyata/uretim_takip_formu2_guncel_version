package com.example.uretim_takip_formu2

import android.os.Bundle
import android.os.Parcelable
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.uretim_takip_formu2.ui.theme.Uretim_takip_formu2Theme
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST
import java.text.SimpleDateFormat
import java.util.*

// --- SABİTLER VE VERİ MODELLERİ ---
private const val GOOGLE_APPS_SCRIPT_BASE_URL = BuildConfig.APPS_SCRIPT_URL

// Şifreyi anahtar, kullanıcı adını değer yapıyoruz.
private val ustaSifreleri = mapOf(
    "2018" to "Nuh Köse",
    "2020" to "Rıdvan Atılgan",
    "2025" to "Öncay Akyörük",
    "2310" to "Ozan Alaca",
    "1214" to "Rasim Pekzös",
    "1144" to "Arda Çiftçi",
    "2255" to "Fatma Kezci",
    "4433" to "Emre Kocaeli",
    "5522" to "Berkan Yakın",
    "3311" to "Efe Özdemir"
)
private val vardiyalar = listOf("1. Vardiya", "2. Vardiya", "3. Vardiya")

@Parcelize
data class PaletKaydi(
    val id: UUID = UUID.randomUUID(),
    var koliAdedi: Int,
    val saat: String,
    val isTamPalet: Boolean
) : Parcelable

// PaletGonderi modeli güncellendi
data class PaletGonderi(
    @SerializedName("referans_no") val referansNo: String,
    @SerializedName("is_emri_no") val isEmriNo: String,
    @SerializedName("makine_no") val makineNo: String,
    @SerializedName("vardiya_no") val vardiyaNo: String,
    @SerializedName("hedef_koli") val hedefKoli: Int,
    @SerializedName("koli_adedi") val koliAdedi: Int,
    @SerializedName("saat") val saat: String,
    @SerializedName("toplam_koli") val toplamKoli: Int,
    @SerializedName("kalan_koli") val kalanKoli: Int,
    @SerializedName("vardiya_kolisi") val vardiyaKolisi: Int
)

@Parcelize
data class KilitDurumu(
    val genelAyarlar: Boolean = false,
    val vardiya: Boolean = false
) : Parcelable {
    fun isAnyLocked(): Boolean = genelAyarlar || vardiya
}

// --- AĞ İLETİŞİMİ (RETROFIT) ---
interface ApiService {
    @Headers("Content-Type: text/plain;charset=utf-8")
    @POST("exec")
    suspend fun gonderPaletVerisi(@Body veri: PaletGonderi)
}

object RetrofitIstemcisi {
    val api: ApiService by lazy {
        Retrofit.Builder()
            .baseUrl(GOOGLE_APPS_SCRIPT_BASE_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Uretim_takip_formu2Theme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    UretimTakipEkrani()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UretimTakipEkrani() {
    // --- STATE DEĞİŞKENLERİ ---
    var referansNo by rememberSaveable { mutableStateOf("") }
    var isEmriNo by rememberSaveable { mutableStateOf("") }
    var siparisHedef by rememberSaveable { mutableStateOf("") }
    var koliSayisi by rememberSaveable { mutableStateOf("") }
    var seciliMakine by rememberSaveable { mutableStateOf("") }
    var seciliVardiya by rememberSaveable { mutableStateOf("") }
    var kilitDurumu by rememberSaveable { mutableStateOf(KilitDurumu()) }
    var tamamlananKayitlar by rememberSaveable { mutableStateOf<List<PaletKaydi>>(emptyList()) }
    var devredenKoliSayisi by rememberSaveable { mutableStateOf(0) }
    var devredenPaletSayisi by rememberSaveable { mutableStateOf(0) }

    // --- ONAY VE SIFIRLAMA BİLGİ STATE'LERİ ---
    var sonOnaylayan by rememberSaveable { mutableStateOf("") }
    var isEmriSifirlayan by rememberSaveable { mutableStateOf("") }
    var sifreDialoguGoster by remember { mutableStateOf<String?>(null) }
    var girilenSifre by remember { mutableStateOf("") }
    var sifreHatasi by remember { mutableStateOf(false) }

    // --- ZAMAN SAYACI İÇİN YENİ STATE'LER ---
    var sonGonderimZamani by rememberSaveable { mutableStateOf(0L) }
    var kalanSure by remember { mutableStateOf(0L) }
    val GONDERIM_ARALIGI = 5 * 60 * 1000 // 5 dakika (milisaniye cinsinden)

    // --- DİYALOG STATE'LERİ ---
    var tamPaletOnayDialoguGoster by remember { mutableStateOf(false) }
    var isSonuDialoguGoster by remember { mutableStateOf(false) }
    var isSonuKoliAdedi by rememberSaveable { mutableStateOf("") }
    var isEmriSifirlaOnayDialoguGoster by remember { mutableStateOf(false) }
    var vardiyaSifirlaOnayDialoguGoster by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()

    // --- HESAPLANAN DEĞERLER ---
    val hedefKoliSayisi = siparisHedef.toIntOrNull() ?: 0
    val vardiyadaUretilenKoliSayisi = tamamlananKayitlar.sumOf { it.koliAdedi }
    val toplamKoliSayisi = devredenKoliSayisi + vardiyadaUretilenKoliSayisi
    val uretilenPaletSayisi = tamamlananKayitlar.count { it.isTamPalet } + devredenPaletSayisi
    val ilerleme = if (hedefKoliSayisi > 0) (toplamKoliSayisi.toFloat() / hedefKoliSayisi.toFloat()) else 0f

    // Kalan süreyi her saniye güncelleyen coroutine
    LaunchedEffect(key1 = sonGonderimZamani) {
        while (true) {
            val simdikiZaman = System.currentTimeMillis()
            val gecenSure = simdikiZaman - sonGonderimZamani
            kalanSure = if (gecenSure < GONDERIM_ARALIGI) GONDERIM_ARALIGI - gecenSure else 0L
            delay(1000) // Her saniye kontrol et
        }
    }

    // --- FONKSİYONLAR ---
    fun sifreKontrolu() {
        val kullaniciAdi = ustaSifreleri[girilenSifre]

        if (kullaniciAdi != null) {
            val saat = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            when (sifreDialoguGoster) {
                "onay" -> {
                    // Ayarlar kilitleniyor
                    kilitDurumu = KilitDurumu(
                        genelAyarlar = true,
                        vardiya = true
                    )
                    sonOnaylayan = "$kullaniciAdi - $saat - Kilitledi"
                }
                "duzenle" -> {
                    // Kilitler açılıyor
                    kilitDurumu = KilitDurumu(
                        genelAyarlar = false,
                        vardiya = false
                    )
                    sonOnaylayan = "$kullaniciAdi - $saat - Kilidi Açtı"
                }
                "sifirla" -> {
                    isEmriSifirlaOnayDialoguGoster = true
                    isEmriSifirlayan = "$kullaniciAdi - $saat"
                }
            }
            sifreDialoguGoster = null
            girilenSifre = ""
            sifreHatasi = false
        } else {
            sifreHatasi = true
        }
    }

    fun gonderKayit(koliAdedi: Int, isTamPalet: Boolean) {
        val tarihSaat = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault()).format(Date())
        val yeniKayit = PaletKaydi(koliAdedi = koliAdedi, saat = tarihSaat, isTamPalet = isTamPalet)

        val guncelToplamKoli = toplamKoliSayisi + koliAdedi
        val guncelVardiyaKoli = vardiyadaUretilenKoliSayisi + koliAdedi
        val kalanKoli = hedefKoliSayisi - guncelToplamKoli

        tamamlananKayitlar = listOf(yeniKayit) + tamamlananKayitlar

        coroutineScope.launch {
            try {
                val gonderi = PaletGonderi(
                    referansNo = referansNo,
                    isEmriNo = isEmriNo,
                    makineNo = seciliMakine,
                    vardiyaNo = seciliVardiya,
                    hedefKoli = hedefKoliSayisi,
                    koliAdedi = koliAdedi,
                    saat = tarihSaat,
                    toplamKoli = guncelToplamKoli,
                    kalanKoli = kalanKoli,
                    vardiyaKolisi = guncelVardiyaKoli
                )
                RetrofitIstemcisi.api.gonderPaletVerisi(gonderi)
                Log.d("UretimTakip", "Veri gönderildi: $gonderi")

            } catch (e: Exception) {
                Log.e("UretimTakip", "Ağ hatası!", e)
                tamamlananKayitlar = tamamlananKayitlar.drop(1)
            }
        }
    }


    fun vardiyaDevret() {
        // Mevcut üretim verilerini devret
        devredenKoliSayisi += vardiyadaUretilenKoliSayisi
        devredenPaletSayisi += tamamlananKayitlar.count { it.isTamPalet }
        tamamlananKayitlar = emptyList()

        // Otomatik olarak bir sonraki vardiyaya geç
        val mevcutIndex = vardiyalar.indexOf(seciliVardiya)
        val sonrakiIndex = (mevcutIndex + 1) % vardiyalar.size
        seciliVardiya = vardiyalar[sonrakiIndex]

        // Diyaloğu kapat
        vardiyaSifirlaOnayDialoguGoster = false
    }

    // --- ANA EKRAN DÜZENİ ---
    Row(modifier = Modifier.fillMaxSize()) {
        // --- SOL PANEL: USTA AYARLARI ---
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Usta Ayarları", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 16.dp))

            OutlinedTextField(value = referansNo, onValueChange = { referansNo = it }, label = { Text("Referans Numarası") }, modifier = Modifier.fillMaxWidth(), enabled = !kilitDurumu.genelAyarlar)
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(value = isEmriNo, onValueChange = { isEmriNo = it }, label = { Text("İş Emri Numarası") }, modifier = Modifier.fillMaxWidth(), enabled = !kilitDurumu.genelAyarlar)
            Spacer(modifier = Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                DropdownMenu(label = "Makine", items = listOf("T1", "T2", "T3", "T4", "T5"), selectedItem = seciliMakine, onItemSelected = { seciliMakine = it }, modifier = Modifier.weight(1f), enabled = !kilitDurumu.genelAyarlar)
                Spacer(modifier = Modifier.width(8.dp))
                DropdownMenu(
                    label = "Vardiya",
                    items = vardiyalar,
                    selectedItem = seciliVardiya,
                    onItemSelected = { seciliVardiya = it }, // Sadece seçimi günceller
                    modifier = Modifier.weight(1f),
                    enabled = !kilitDurumu.vardiya // Kilide göre aktif/pasif olur
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(value = siparisHedef, onValueChange = { siparisHedef = it.filter { c -> c.isDigit() } }, label = { Text("Hedef Koli Sayısı") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(), enabled = !kilitDurumu.genelAyarlar)
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(value = koliSayisi, onValueChange = { koliSayisi = it.filter { c -> c.isDigit() } }, label = { Text("Palet Üstü Koli Sayısı") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(), enabled = !kilitDurumu.genelAyarlar)

            Spacer(modifier = Modifier.height(16.dp))

            // Ayarları Onayla/Düzenle Butonu ve Bilgi Metni
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (kilitDurumu.isAnyLocked()) {
                    Button(
                        onClick = { sifreDialoguGoster = "duzenle" }, // "düzenle" modunda aç
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Düzenle")
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("AYARLARI DÜZENLE", fontSize = 18.sp)
                    }
                } else {
                    Button(
                        onClick = {
                            if (referansNo.isNotBlank() && isEmriNo.isNotBlank() && seciliMakine.isNotBlank() && seciliVardiya.isNotBlank() && siparisHedef.isNotBlank() && koliSayisi.isNotBlank()) {
                                sifreDialoguGoster = "onay" // "onay" modunda aç
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        enabled = referansNo.isNotBlank() && isEmriNo.isNotBlank() && seciliMakine.isNotBlank() && seciliVardiya.isNotBlank() && siparisHedef.isNotBlank() && koliSayisi.isNotBlank()
                    ) {
                        Icon(Icons.Default.Check, contentDescription = "Onayla")
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("AYARLARI ONAYLA", fontSize = 18.sp)
                    }
                }
                if (sonOnaylayan.isNotBlank()) {
                    Text(
                        text = "Son İşlem: $sonOnaylayan",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            // Hedef Tamamlandı Uyarısı
            if (hedefKoliSayisi > 0 && toplamKoliSayisi >= hedefKoliSayisi) {
                Text(
                    text = "HEDEF TAMAMLANDI!",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.titleLarge,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 16.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Palet Sayacı
            Text(
                text = "Üretilen Palet: $uretilenPaletSayisi",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(progress = { ilerleme }, modifier = Modifier
                .fillMaxWidth()
                .height(8.dp))

            Spacer(modifier = Modifier.weight(1f))

            // Koli Kartları
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("TOPLAM ÜRETİLEN KOLİ", style = MaterialTheme.typography.titleLarge, fontSize = 22.sp)
                    Text(text = "$toplamKoliSayisi", style = MaterialTheme.typography.displayMedium, fontSize = 52.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("VARDİYADA ÜRETİLEN KOLİ", style = MaterialTheme.typography.titleMedium)
                    Text(text = "$vardiyadaUretilenKoliSayisi", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            // Sıfırlama Butonları
            Row(Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { vardiyaSifirlaOnayDialoguGoster = true },
                    modifier = Modifier.weight(1f),
                    enabled = kilitDurumu.isAnyLocked() // Sadece ayarlar kilitliyken vardiya devredilebilir
                ) { Text("VARDİYAYI SIFIRLA") }

                Spacer(modifier = Modifier.width(8.dp))

                // İş Emri Sıfırla Butonu ve Bilgi Metni
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Button(
                        onClick = { sifreDialoguGoster = "sifirla" },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("İŞ EMRİNİ SIFIRLA") }

                    if (isEmriSifirlayan.isNotBlank()) {
                        Text(
                            text = "En Son: $isEmriSifirlayan",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // --- SAĞ PANEL: PERSONEL KULLANIMI ---
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Button(
                onClick = {
                    tamPaletOnayDialoguGoster = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp, bottom = 8.dp)
                    .height(100.dp),
                enabled = kilitDurumu.isAnyLocked() && koliSayisi.isNotBlank() && kalanSure <= 0
            ) {
                if (kalanSure > 0) {
                    val dakika = kalanSure / 1000 / 60
                    val saniye = (kalanSure / 1000) % 60
                    Text(
                        text = String.format("BEKLEYİN %02d:%02d", dakika, saniye),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Text("TAM PALET BİTTİ", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }
            OutlinedButton(
                onClick = { isSonuDialoguGoster = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
                    .height(60.dp),
                enabled = kilitDurumu.isAnyLocked(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("İş Sonu Koli Gönder", fontSize = 18.sp)
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
            Text("Vardiya Kayıtları", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(modifier = Modifier.fillMaxSize()) {
                itemsIndexed(tamamlananKayitlar, key = { _, item -> item.id }) { _, kayit ->
                    PaletKayitKarti(palet = kayit)
                }
            }
        }
    }

    // --- DIALOG PENCERELERİ ---
    if (sifreDialoguGoster != null) {
        AlertDialog(
            onDismissRequest = { sifreDialoguGoster = null; sifreHatasi = false; girilenSifre = "" },
            title = { Text("Usta Şifresi") },
            text = {
                Column {
                    OutlinedTextField(
                        value = girilenSifre,
                        onValueChange = { girilenSifre = it },
                        label = { Text("Şifre") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        isError = sifreHatasi
                    )
                    if (sifreHatasi) {
                        Text(
                            "Hatalı şifre!",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            },
            confirmButton = { Button(onClick = { sifreKontrolu() }) { Text("Giriş Yap") } },
            dismissButton = { TextButton(onClick = { sifreDialoguGoster = null; sifreHatasi = false; girilenSifre = "" }) { Text("İptal") } }
        )
    }

    if (tamPaletOnayDialoguGoster) {
        AlertDialog(
            onDismissRequest = { tamPaletOnayDialoguGoster = false },
            title = { Text("Tam Palet Onayı") },
            text = { Text("${koliSayisi} kolilik tam palet üretildi olarak kaydedilecek. Onaylıyor musunuz?") },
            confirmButton = {
                Button(onClick = {
                    gonderKayit(koliSayisi.toIntOrNull() ?: 0, isTamPalet = true)
                    sonGonderimZamani = System.currentTimeMillis() // Sayacı başlat
                    tamPaletOnayDialoguGoster = false
                }) { Text("Evet, Onayla") }
            },
            dismissButton = { TextButton(onClick = { tamPaletOnayDialoguGoster = false }) { Text("İptal") } }
        )
    }

    if (isSonuDialoguGoster) {
        AlertDialog(
            onDismissRequest = { isSonuDialoguGoster = false; isSonuKoliAdedi = "" },
            title = { Text("İş Sonu Koli Gönder") },
            text = {
                OutlinedTextField(
                    value = isSonuKoliAdedi,
                    onValueChange = { isSonuKoliAdedi = it.filter { c -> c.isDigit() } },
                    label = { Text("Gönderilecek Koli Adedi") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val adet = isSonuKoliAdedi.toIntOrNull()
                        if (adet != null && adet > 0) {
                            gonderKayit(adet, isTamPalet = false)
                            isSonuKoliAdedi = ""
                            isSonuDialoguGoster = false
                        }
                    },
                    enabled = (isSonuKoliAdedi.toIntOrNull() ?: 0) > 0
                ) { Text("Gönder") }
            },
            dismissButton = { TextButton(onClick = { isSonuDialoguGoster = false; isSonuKoliAdedi = "" }) { Text("İptal") } }
        )
    }

    if (vardiyaSifirlaOnayDialoguGoster) {
        AlertDialog(
            onDismissRequest = { vardiyaSifirlaOnayDialoguGoster = false },
            title = { Text("Vardiyayı Sıfırla ve Devret?") },
            text = { Text("Bu işlem, mevcut vardiyada üretilen koli ve paletleri toplam üretime devredecek ve otomatik olarak bir sonraki vardiyaya geçecektir. Emin misiniz?") },
            confirmButton = {
                Button(onClick = {
                    vardiyaDevret() // Yeni otomatik devir fonksiyonu
                }) { Text("Evet, Devret") }
            },
            dismissButton = { TextButton(onClick = { vardiyaSifirlaOnayDialoguGoster = false }) { Text("İptal") } }
        )
    }

    if (isEmriSifirlaOnayDialoguGoster) {
// ESKİ HALİ:
// private const val GOOGLE_APPS_SCRIPT_BASE_URL = "https://..."
// YENİ HALİ:
        private const val GOOGLE_APPS_SCRIPT_BASE_URL = BuildConfig.APPS_SCRIPT_URL
        AlertDialog(
            onDismissRequest = { isEmriSifirlaOnayDialoguGoster = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = "Uyarı") },
            title = { Text("Tüm İş Emrini Sıfırlamak Üzeresiniz!") },
            text = { Text("DİKKAT: '${isEmriSifirlayan.split(" - ")[0]}' adına bu işlem geri alınamaz! Bu iş emrine ait TÜM ayarlar ve üretim verileri (devredenler dahil) tamamen sıfırlanacaktır. Emin misiniz?") },
            confirmButton = {
                Button(
                    onClick = {
                        referansNo = ""; isEmriNo = ""; siparisHedef = ""; koliSayisi = ""; seciliMakine = ""; seciliVardiya = ""
                        devredenKoliSayisi = 0; devredenPaletSayisi = 0
                        tamamlananKayitlar = emptyList()
                        kilitDurumu = KilitDurumu(genelAyarlar = false, vardiya = false)
                        sonOnaylayan = ""
                        // isEmriSifirlayan bilgisi kalsın
                        isEmriSifirlaOnayDialoguGoster = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Evet, Tümünü Sıfırla") }
            },
            dismissButton = { TextButton(onClick = { isEmriSifirlaOnayDialoguGoster = false }) { Text("İptal") } }
        )
    }
}

@Composable
fun PaletKayitKarti(palet: PaletKaydi) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = if (palet.isTamPalet) null else BorderStroke(1.dp, MaterialTheme.colorScheme.secondary)
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (palet.isTamPalet) "Tam Palet" else "Ek Koli",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (palet.isTamPalet) FontWeight.Normal else FontWeight.Bold
            )
            Text(text = "${palet.koliAdedi} Koli", style = MaterialTheme.typography.bodyLarge)
            Text(text = palet.saat.substringAfter(" "), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DropdownMenu(label: String, items: List<String>, selectedItem: String, onItemSelected: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (enabled) expanded = !expanded }, modifier = modifier) {
        OutlinedTextField(
            value = selectedItem, onValueChange = {},
            readOnly = true, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(),
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            enabled = enabled
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = { Text(item) },
                    onClick = { onItemSelected(item); expanded = false },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
        }
    }
}

@Preview(showBackground = true, device = "spec:width=1280dp,height=800dp,dpi=240")
@Composable
fun UretimTakipEkraniPreview() {
    Uretim_takip_formu2Theme {
        UretimTakipEkrani()
    }
}
