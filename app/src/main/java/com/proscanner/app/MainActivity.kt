package com.proscanner.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF00897B),
                    secondary = Color(0xFF00BFA5)
                )
            ) {
                ProScannerApp(activity = this)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProScannerApp(activity: Activity) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var rawPages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var filteredPages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var selectedFilter by remember { mutableStateOf(ScanFilter.ORIGINAL) }

    // Gestione guidata Carta d'Identità: 0 = normale, 1 = attesa fronte, 2 = attesa retro
    var idCardStep by remember { mutableStateOf(0) }
    var idCardFrontBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showBackPromptDialog by remember { mutableStateOf(false) }

    var isProcessing by remember { mutableStateOf(false) }
    var ocrText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(rawPages, selectedFilter) {
        if (rawPages.isEmpty()) {
            filteredPages = emptyList()
        } else {
            isProcessing = true
            filteredPages = withContext(Dispatchers.Default) {
                rawPages.map { ImageFilters.applyFilter(it, selectedFilter) }
            }
            isProcessing = false
        }
    }

    val scannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val uris = scanResult?.pages?.map { it.imageUri }.orEmpty()
            if (uris.isNotEmpty()) {
                scope.launch {
                    isProcessing = true
                    val loaded = withContext(Dispatchers.IO) {
                        uris.mapNotNull { loadBitmapFromUri(context, it) }
                    }

                    when (idCardStep) {
                        1 -> {
                            // Fronte acquisito -> chiedi subito il Retro
                            if (loaded.isNotEmpty()) {
                                idCardFrontBitmap = loaded.first()
                                showBackPromptDialog = true
                            }
                        }
                        2 -> {
                            // Retro acquisito -> unisci Fronte e Retro su 1 foglio A4
                            val front = idCardFrontBitmap
                            if (front != null && loaded.isNotEmpty()) {
                                val merged = withContext(Dispatchers.Default) {
                                    PdfAndExportHelper.combineIdCardOnSinglePage(front, loaded.first())
                                }
                                rawPages = listOf(merged)
                                selectedFilter = ScanFilter.ORIGINAL
                            }
                            idCardStep = 0
                            idCardFrontBitmap = null
                        }
                        else -> {
                            rawPages = loaded
                            selectedFilter = ScanFilter.ORIGINAL
                        }
                    }
                    isProcessing = false
                }
            }
        } else {
            // Se l'utente annulla durante la procedura ID Card, resetta lo stato
            if (idCardStep != 0) {
                idCardStep = 0
                idCardFrontBitmap = null
            }
        }
    }

    fun launchScanner(pageLimit: Int) {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(pageLimit)
            .setResultFormats(RESULT_FORMAT_JPEG)
            .setScannerMode(SCANNER_MODE_FULL)
            .build()

        val scanner = GmsDocumentScanning.getClient(options)
        scanner.getStartScanIntent(activity)
            .addOnSuccessListener { intentSender ->
                scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            .addOnFailureListener {
                Toast.makeText(context, "Errore avvio scanner: ${it.message}", Toast.LENGTH_LONG).show()
            }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.app_logo),
                            contentDescription = "Logo ProScanner",
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Text("ProScanner", fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    if (filteredPages.isNotEmpty()) {
                        IconButton(onClick = {
                            rawPages = emptyList()
                            ocrText = null
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Pulisci")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (filteredPages.isEmpty()) {
                Spacer(modifier = Modifier.weight(1f))

                Image(
                    painter = painterResource(id = R.drawable.app_logo),
                    contentDescription = "Logo ProScanner",
                    modifier = Modifier
                        .size(110.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .align(Alignment.CenterHorizontally)
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "ProScanner",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )

                Text(
                    text = "Scansione Professionale & OCR",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )

                Spacer(modifier = Modifier.height(28.dp))

                Button(
                    onClick = {
                        idCardStep = 0
                        launchScanner(pageLimit = 30)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.DocumentScanner, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text("Scansiona Documento (Multipagina)", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = {
                        idCardStep = 1
                        idCardFrontBitmap = null
                        Toast.makeText(context, "Passo 1/2: Scansiona il FRONTE", Toast.LENGTH_LONG).show()
                        launchScanner(pageLimit = 1)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.Badge, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text("Carta d'Identità (Fronte/Retro su 1 foglio)", fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.weight(1f))
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(filteredPages) { index, bmp ->
                            Card(
                                elevation = CardDefaults.cardElevation(4.dp),
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(300.dp)
                            ) {
                                Box(Modifier.fillMaxSize()) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Pagina ${index + 1}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color(0xFFF5F5F5))
                                    )
                                    Text(
                                        text = "${index + 1}/${filteredPages.size}",
                                        color = Color.White,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color.Black.copy(alpha = 0.6f))
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (isProcessing) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                }

                Text("Filtri Miglioramento", fontWeight = FontWeight.Medium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ScanFilter.entries) { filter ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter },
                            label = { Text(filter.label) },
                            leadingIcon = if (selectedFilter == filter) {
                                { Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                isProcessing = true
                                try {
                                    ocrText = withContext(Dispatchers.Default) {
                                        OcrHelper.extractTextFromBitmaps(filteredPages)
                                    }
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Errore OCR: ${e.message}", Toast.LENGTH_SHORT).show()
                                }
                                isProcessing = false
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.TextSnippet, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("OCR")
                    }

                    Button(
                        onClick = {
                            val pdf = PdfAndExportHelper.createPdfFile(context, filteredPages)
                            PdfAndExportHelper.shareFile(context, pdf, "application/pdf")
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Invia PDF")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val jpg = PdfAndExportHelper.createJpegFile(context, filteredPages.first())
                            PdfAndExportHelper.shareFile(context, jpg, "image/jpeg")
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Invia JPEG")
                    }

                    OutlinedButton(
                        onClick = {
                            val pdf = PdfAndExportHelper.createPdfFile(context, filteredPages)
                            val saved = PdfAndExportHelper.saveToDownloads(context, pdf, "application/pdf")
                            val msg = if (saved) "Salvato in Download/ProScanner" else "Errore nel salvataggio"
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Salva PDF")
                    }
                }
            }
        }
    }

    // DIALOG GUIDATO PER IL RETRO DELLA CARTA D'IDENTITÀ
    if (showBackPromptDialog) {
        AlertDialog(
            onDismissRequest = {
                showBackPromptDialog = false
                idCardStep = 0
                idCardFrontBitmap = null
            },
            title = { Text("Fronte acquisito! (1/2)") },
            text = { Text("Ora gira il documento e premi il tasto qui sotto per scansionare il RETRO.") },
            confirmButton = {
                Button(onClick = {
                    showBackPromptDialog = false
                    idCardStep = 2
                    launchScanner(pageLimit = 1)
                }) {
                    Text("Scansiona Retro")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showBackPromptDialog = false
                    idCardStep = 0
                    idCardFrontBitmap = null
                }) {
                    Text("Annulla")
                }
            }
        )
    }

    // DIALOG RISULTATO OCR
    ocrText?.let { text ->
        AlertDialog(
            onDismissRequest = { ocrText = null },
            title = { Text("Testo Rilevato (OCR)") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(text)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Testo OCR", text))
                    Toast.makeText(context, "Testo copiato negli appunti", Toast.LENGTH_SHORT).show()
                    ocrText = null
                }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copia")
                }
            },
            dismissButton = {
                TextButton(onClick = { ocrText = null }) {
                    Text("Chiudi")
                }
            }
        )
    }
}

private fun loadBitmapFromUri(context: Context, uri: Uri): Bitmap? {
    return context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream)
    }
}
