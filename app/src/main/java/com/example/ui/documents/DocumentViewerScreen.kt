package com.example.ui.documents

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.DocumentKind
import com.example.core.model.DocumentViewerRequest
import com.example.engine.documents.DocumentUriHelper
import com.example.engine.documents.DocxBlock
import com.example.engine.documents.DocxDocument
import com.example.engine.documents.DocxParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentViewerScreen(
    request: DocumentViewerRequest,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("document_viewer_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("document_viewer_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.nav_back_cd),
                            )
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = request.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when (request.kind) {
                                    DocumentKind.PDF -> stringResource(R.string.doc_badge_pdf)
                                    DocumentKind.DOCX -> stringResource(R.string.doc_badge_docx)
                                    DocumentKind.LEGACY_DOC -> stringResource(R.string.doc_badge_legacy_doc)
                                    DocumentKind.UNSUPPORTED -> stringResource(R.string.doc_badge_unsupported)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { DocumentUriHelper.shareDocument(context, request) },
                            modifier = Modifier.testTag("document_viewer_share_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.downloads_action_share),
                            )
                        }
                        IconButton(
                            onClick = { DocumentUriHelper.openExternally(context, request) },
                            modifier = Modifier.testTag("document_viewer_open_external_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInNew,
                                contentDescription = stringResource(R.string.doc_open_externally),
                            )
                        }
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            when (request.kind) {
                DocumentKind.PDF -> PdfViewerContent(
                    request = request,
                    onOpenExternal = { DocumentUriHelper.openExternally(context, request) },
                )
                DocumentKind.DOCX -> DocxReaderContent(
                    request = request,
                    onOpenExternal = { DocumentUriHelper.openExternally(context, request) },
                )
                DocumentKind.LEGACY_DOC -> ExternalHandoffCard(
                    title = stringResource(R.string.doc_legacy_title),
                    body = stringResource(R.string.doc_legacy_body),
                    onOpenExternal = { DocumentUriHelper.openExternally(context, request) },
                )
                DocumentKind.UNSUPPORTED -> ExternalHandoffCard(
                    title = stringResource(R.string.doc_unsupported_title),
                    body = stringResource(R.string.doc_unsupported_body),
                    onOpenExternal = { DocumentUriHelper.openExternally(context, request) },
                )
            }
        }
    }
}

private class PdfSessionHandle(
    val pfd: ParcelFileDescriptor,
    val renderer: PdfRenderer,
    val mutex: Mutex = Mutex(),
) {
    fun closeQuietly() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}

@Composable
private fun PdfViewerContent(
    request: DocumentViewerRequest,
    onOpenExternal: () -> Unit,
) {
    val context = LocalContext.current
    var pdfHandle by remember(request.uriString) { mutableStateOf<PdfSessionHandle?>(null) }
    var pageCount by remember(request.uriString) { mutableIntStateOf(0) }
    var currentPage by remember(request.uriString) { mutableIntStateOf(0) }
    var renderedBitmap by remember(request.uriString) { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember(request.uriString) { mutableStateOf(true) }
    var errorMessage by remember(request.uriString) { mutableStateOf<String?>(null) }

    var zoom by remember(currentPage, request.uriString) { mutableFloatStateOf(1f) }
    var offsetX by remember(currentPage, request.uriString) { mutableFloatStateOf(0f) }
    var offsetY by remember(currentPage, request.uriString) { mutableFloatStateOf(0f) }

    DisposableEffect(request.uriString) {
        onDispose {
            renderedBitmap = null
            pdfHandle?.closeQuietly()
            pdfHandle = null
        }
    }

    LaunchedEffect(request.uriString) {
        isLoading = true
        errorMessage = null
        val opened = withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(request.uriString)
                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    ?: error("Unable to open this PDF file.")
                val renderer = try {
                    PdfRenderer(pfd)
                } catch (t: Throwable) {
                    runCatching { pfd.close() }
                    throw t
                }
                PdfSessionHandle(pfd = pfd, renderer = renderer)
            }
        }
        opened.onSuccess { handle ->
            pdfHandle?.closeQuietly()
            pdfHandle = handle
            pageCount = handle.renderer.pageCount
            currentPage = 0
            if (pageCount <= 0) {
                errorMessage = "This PDF contains no readable pages."
                isLoading = false
            }
        }.onFailure { err ->
            errorMessage = err.message ?: "Unable to open PDF file."
            isLoading = false
        }
    }

    LaunchedEffect(pdfHandle, currentPage) {
        val handle = pdfHandle ?: return@LaunchedEffect
        if (pageCount <= 0 || currentPage !in 0 until pageCount) return@LaunchedEffect
        isLoading = true
        val result = withContext(Dispatchers.IO) {
            handle.mutex.withLock {
                runCatching {
                    handle.renderer.openPage(currentPage).use { page ->
                        val maxSide = 1920
                        val aspect = if (page.height > 0) page.width.toFloat() / page.height.toFloat() else 0.75f
                        val targetW = if (aspect >= 1f) maxSide else (maxSide * aspect).toInt().coerceAtLeast(320)
                        val targetH = if (aspect >= 1f) (maxSide / aspect).toInt().coerceAtLeast(320) else maxSide
                        val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(AndroidColor.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        }
        result.onSuccess { bmp ->
            renderedBitmap = bmp
            isLoading = false
        }.onFailure { err ->
            errorMessage = err.message ?: "Could not render page ${currentPage + 1}."
            isLoading = false
        }
    }

    when {
        errorMessage != null -> ExternalHandoffCard(
            title = stringResource(R.string.doc_open_error_title),
            body = errorMessage.orEmpty(),
            onOpenExternal = onOpenExternal,
        )
        else -> Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .pointerInput(currentPage) {
                    detectTransformGestures { _, pan, gestureZoom, _ ->
                        val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                        zoom = nextZoom
                        if (nextZoom > 1f) {
                            val maxPanX = (size.width * (nextZoom - 1f)) / 2f
                            val maxPanY = (size.height * (nextZoom - 1f)) / 2f
                            offsetX = (offsetX + pan.x).coerceIn(-maxPanX, maxPanX)
                            offsetY = (offsetY + pan.y).coerceIn(-maxPanY, maxPanY)
                        } else {
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                },
        ) {
            renderedBitmap?.let { bitmap ->
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "PDF page ${currentPage + 1} of $pageCount",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 16.dp)
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offsetX
                            translationY = offsetY
                        },
                )
            }

            AnimatedVisibility(
                visible = isLoading,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(36.dp))
            }

            if (pageCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 20.dp)
                        .testTag("pdf_page_controls"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        IconButton(
                            onClick = { if (currentPage > 0) currentPage -= 1 },
                            enabled = currentPage > 0,
                            modifier = Modifier.testTag("pdf_prev_page_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = stringResource(R.string.doc_prev_page_cd),
                            )
                        }
                        Text(
                            text = "${currentPage + 1} / $pageCount",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("pdf_page_indicator"),
                        )
                        IconButton(
                            onClick = { if (currentPage < pageCount - 1) currentPage += 1 },
                            enabled = currentPage < pageCount - 1,
                            modifier = Modifier.testTag("pdf_next_page_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.doc_next_page_cd),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DocxReaderContent(
    request: DocumentViewerRequest,
    onOpenExternal: () -> Unit,
) {
    val context = LocalContext.current
    var document by remember(request.uriString) { mutableStateOf<DocxDocument?>(null) }
    var isLoading by remember(request.uriString) { mutableStateOf(true) }
    var errorMessage by remember(request.uriString) { mutableStateOf<String?>(null) }

    LaunchedEffect(request.uriString) {
        isLoading = true
        errorMessage = null
        val parsed = withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(request.uriString)
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    DocxParser.parseStream(stream).getOrThrow()
                } ?: error("Unable to open this DOCX file.")
            }
        }
        parsed.onSuccess { doc ->
            document = doc
            isLoading = false
        }.onFailure { err ->
            errorMessage = err.message ?: "Unable to read this DOCX document."
            isLoading = false
        }
    }

    when {
        isLoading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(36.dp))
        }
        errorMessage != null -> ExternalHandoffCard(
            title = stringResource(R.string.doc_open_error_title),
            body = errorMessage.orEmpty(),
            onOpenExternal = onOpenExternal,
        )
        document?.blocks.isNullOrEmpty() -> ExternalHandoffCard(
            title = stringResource(R.string.doc_empty_title),
            body = stringResource(R.string.doc_empty_body),
            onOpenExternal = onOpenExternal,
        )
        else -> {
            val doc = document!!
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("docx_reader_list"),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(doc.blocks) { block ->
                    when (block) {
                        is DocxBlock.Heading -> {
                            val style = when (block.level) {
                                1 -> MaterialTheme.typography.headlineSmall
                                2 -> MaterialTheme.typography.titleLarge
                                else -> MaterialTheme.typography.titleMedium
                            }
                            Text(
                                text = block.text,
                                style = style,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        is DocxBlock.Paragraph -> {
                            val annotated = buildAnnotatedString {
                                if (block.isBullet) {
                                    append("•  ")
                                }
                                for (run in block.runs) {
                                    if (run.isBold) {
                                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                                            append(run.text)
                                        }
                                    } else {
                                        append(run.text)
                                    }
                                }
                            }
                            Text(
                                text = annotated,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(start = if (block.isBullet) 8.dp else 0.dp),
                            )
                        }
                        is DocxBlock.Table -> {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                            ) {
                                Column {
                                    block.rows.forEachIndexed { rowIndex, row ->
                                        Row(
                                            modifier = Modifier
                                                .background(
                                                    if (rowIndex == 0) {
                                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                                    } else {
                                                        Color.Transparent
                                                    }
                                                )
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        ) {
                                            row.forEach { cell ->
                                                Text(
                                                    text = cell,
                                                    style = if (rowIndex == 0) {
                                                        MaterialTheme.typography.labelLarge
                                                    } else {
                                                        MaterialTheme.typography.bodySmall
                                                    },
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.width(120.dp),
                                                )
                                            }
                                        }
                                        if (rowIndex < block.rows.lastIndex) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (doc.truncated) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.doc_truncated_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExternalHandoffCard(
    title: String,
    body: String,
    onOpenExternal: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(24.dp),
                ),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onOpenExternal,
                    modifier = Modifier.testTag("document_open_external_cta"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.doc_open_externally))
                }
            }
        }
    }
}
