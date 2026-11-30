package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.DetectedElementType
import com.example.ui.viewmodel.AiTaskState
import com.example.ui.viewmodel.StudioViewModel
import kotlin.math.max
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DecomposerScreen(
    viewModel: StudioViewModel,
    onNavigateBack: () -> Unit,
    onOpenInEditor: () -> Unit
) {
    val state by viewModel.decomposerState.collectAsStateWithLifecycle()
    var convertTextToEditable by remember { mutableStateOf(true) }
    var useAiCleanFill by remember { mutableStateOf(true) }
    var customBoxMode by remember { mutableStateOf(false) }

    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }

    val thumbPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> if (uri != null) viewModel.loadDecomposerFromUri(uri) }
    )

    BackHandler { onNavigateBack() }

    val selectedElement = remember(state.elements, state.selectedElementId) {
        state.elements.firstOrNull { it.id == state.selectedElementId }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Thumbnail Decomposer", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Tap any text, logo or photo to separate or delete",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.undoDecomposerEdit() },
                        enabled = state.canUndo,
                        modifier = Modifier.testTag("decomposer_undo_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Undo,
                            contentDescription = state.undoLabel?.let { "Undo $it" } ?: "Undo"
                        )
                    }
                    IconButton(
                        onClick = { viewModel.redoDecomposerEdit() },
                        enabled = state.canRedo,
                        modifier = Modifier.testTag("decomposer_redo_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Redo,
                            contentDescription = state.redoLabel?.let { "Redo $it" } ?: "Redo"
                        )
                    }
                    IconButton(
                        onClick = {
                            thumbPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.testTag("decomposer_import_btn")
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Import Thumbnail")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // If no thumbnail loaded yet, show Import + Quick Samples
            val bmp = state.workingBitmap
            if (bmp == null) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(
                            Icons.Filled.AutoAwesomeMosaic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "Import Any Thumbnail or Poster",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Upload any downloaded YouTube thumbnail, banner, or graphic. Tap any text, logo, or subject to separate it into a movable layer or delete it cleanly.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                thumbPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("decomposer_pick_thumbnail_btn")
                        ) {
                            Icon(Icons.Filled.UploadFile, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Select Thumbnail from Gallery")
                        }

                        HorizontalDivider()
                        Text("Or try with built-in sample thumbnails:", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.loadDecomposerFromDrawable(R.drawable.img_sample_thumb_tech) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Tech Thumb")
                            }
                            OutlinedButton(
                                onClick = { viewModel.loadDecomposerFromDrawable(R.drawable.img_sample_thumb_gaming) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Gaming Thumb")
                            }
                        }
                    }
                }
            } else {
                // Interactive Thumbnail Stage with Tappable Bounding Boxes
                val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
                val latestElements by rememberUpdatedState(state.elements)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect.coerceIn(0.6f, 2.2f))
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                        .onSizeChanged { stageSize = it }
                        .pointerInput(customBoxMode) {
                            if (customBoxMode) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        dragStart = start
                                        dragEnd = start
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        dragEnd = change.position
                                    },
                                    onDragEnd = {
                                        val s = dragStart
                                        val e = dragEnd
                                        if (s != null && e != null && stageSize.width > 0 && stageSize.height > 0) {
                                            val xmin = (min(s.x, e.x) / stageSize.width * 1000f).toInt()
                                            val xmax = (max(s.x, e.x) / stageSize.width * 1000f).toInt()
                                            val ymin = (min(s.y, e.y) / stageSize.height * 1000f).toInt()
                                            val ymax = (max(s.y, e.y) / stageSize.height * 1000f).toInt()
                                            if (xmax - xmin > 25 && ymax - ymin > 25) {
                                                viewModel.addManualElementBox(ymin, xmin, ymax, xmax)
                                            }
                                        }
                                        dragStart = null
                                        dragEnd = null
                                        customBoxMode = false
                                    }
                                )
                            } else {
                                detectTapGestures(
                                    onTap = { pos ->
                                        if (stageSize.width == 0 || stageSize.height == 0) return@detectTapGestures
                                        val x1000 = (pos.x / stageSize.width * 1000f).toInt()
                                        val y1000 = (pos.y / stageSize.height * 1000f).toInt()
                                        // Find smallest active box containing the tap point
                                        val hit = latestElements
                                            .filter { !it.isDeleted && x1000 in it.xmin..it.xmax && y1000 in it.ymin..it.ymax }
                                            .minByOrNull { (it.xmax - it.xmin) * (it.ymax - it.ymin) }
                                        viewModel.selectDecomposerElement(hit?.id)
                                    }
                                )
                            }
                        }
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Thumbnail Canvas",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    val primaryColor = MaterialTheme.colorScheme.primary
                    val secondaryColor = MaterialTheme.colorScheme.secondary
                    val tertiaryColor = MaterialTheme.colorScheme.tertiary

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        state.elements.filter { !it.isDeleted }.forEach { el ->
                            val isSel = el.id == state.selectedElementId
                            val left = (el.xmin / 1000f) * size.width
                            val top = (el.ymin / 1000f) * size.height
                            val boxW = ((el.xmax - el.xmin) / 1000f) * size.width
                            val boxH = ((el.ymax - el.ymin) / 1000f) * size.height

                            val boxColor = when {
                                isSel -> secondaryColor
                                el.type == DetectedElementType.TEXT -> primaryColor
                                el.type == DetectedElementType.LOGO -> tertiaryColor
                                else -> Color(0xFF00E676)
                            }
                            drawRect(
                                color = boxColor.copy(alpha = if (isSel) 0.22f else 0.08f),
                                topLeft = Offset(left, top),
                                size = Size(boxW, boxH)
                            )
                            drawRect(
                                color = boxColor,
                                topLeft = Offset(left, top),
                                size = Size(boxW, boxH),
                                style = Stroke(width = if (isSel) 5f else 2.5f)
                            )
                        }

                        // Live manual box drawing preview
                        val s = dragStart
                        val e = dragEnd
                        if (s != null && e != null) {
                            val left = min(s.x, e.x)
                            val top = min(s.y, e.y)
                            drawRect(
                                color = secondaryColor.copy(alpha = 0.2f),
                                topLeft = Offset(left, top),
                                size = Size(kotlin.math.abs(e.x - s.x), kotlin.math.abs(e.y - s.y))
                            )
                            drawRect(
                                color = secondaryColor,
                                topLeft = Offset(left, top),
                                size = Size(kotlin.math.abs(e.x - s.x), kotlin.math.abs(e.y - s.y)),
                                style = Stroke(width = 4f)
                            )
                        }
                    }
                }

                // AI Scan & Custom Box Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.analyzeThumbnailElements() },
                        enabled = state.aiState !is AiTaskState.Loading,
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .testTag("decomposer_scan_ai_btn")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Scan Elements (AI)")
                    }
                    FilterChip(
                        selected = customBoxMode,
                        onClick = { customBoxMode = !customBoxMode },
                        label = { Text(if (customBoxMode) "Draw Box ON" else "Custom Box") },
                        leadingIcon = { Icon(Icons.Filled.CropFree, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("decomposer_custom_box_chip")
                    )
                }

                // AI Task Status Banner
                when (val ai = state.aiState) {
                    is AiTaskState.Loading -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                                Text(ai.message, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    is AiTaskState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = ai.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    is AiTaskState.Success -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = ai.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    AiTaskState.Idle -> {}
                }

                // Detected Element Chips
                if (state.elements.isNotEmpty()) {
                    Text(
                        text = "Detected Elements (${state.elements.count { !it.isDeleted }} active) — Tap to select:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.elements.filter { !it.isDeleted }, key = { it.id }) { el ->
                            FilterChip(
                                selected = el.id == state.selectedElementId,
                                onClick = { viewModel.selectDecomposerElement(el.id) },
                                label = {
                                    Text(
                                        text = if (el.isSeparated) "✓ ${el.label}" else "${el.type.name}: ${el.label}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }

                // Selected Element Action Panel (Separate or Delete!)
                selectedElement?.let { el ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = el.type.label.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = el.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (el.extractedText.isNotBlank()) {
                                        Text(
                                            text = "Text: \"${el.extractedText}\"",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            if (el.type == DetectedElementType.TEXT && el.extractedText.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Extract as Editable Text Layer", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = convertTextToEditable, onCheckedChange = { convertTextToEditable = it })
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("AI Clean Background Fill", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "Reconstruct background behind separated/deleted item",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(checked = useAiCleanFill, onCheckedChange = { useAiCleanFill = it })
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        viewModel.separateTappedElement(
                                            element = el,
                                            convertTextToEditable = convertTextToEditable,
                                            useAiCleanFill = useAiCleanFill
                                        )
                                    },
                                    enabled = state.aiState !is AiTaskState.Loading,
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .height(48.dp)
                                        .testTag("decomposer_separate_btn")
                                ) {
                                    Icon(Icons.Filled.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Separate Layer")
                                }

                                OutlinedButton(
                                    onClick = {
                                        viewModel.deleteTappedElement(
                                            element = el,
                                            useAiCleanFill = useAiCleanFill
                                        )
                                    },
                                    enabled = state.aiState !is AiTaskState.Loading,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("decomposer_delete_btn")
                                ) {
                                    Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Delete")
                                }
                            }
                        }
                    }
                }

                // Send Separated Layers + Cleaned Background to Main Canvas Editor
                Button(
                    onClick = { viewModel.openDecomposedInEditor(onOpenInEditor) },
                    enabled = state.aiState !is AiTaskState.Loading,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("decomposer_open_editor_btn")
                ) {
                    Icon(Icons.Filled.Layers, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (state.separatedLayers.isNotEmpty()) {
                            "Open in Editor (${state.separatedLayers.size} Separated Layers)"
                        } else {
                            "Separate All & Open in Editor"
                        }
                    )
                }
            }
        }
    }
}
