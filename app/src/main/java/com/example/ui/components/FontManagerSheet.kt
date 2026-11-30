package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.FontCatalog
import com.example.ui.theme.StudioFont

private enum class FontManagerTab(val label: String) {
    ALL("All Fonts"),
    BUILTIN("Built-in"),
    CUSTOM("My Fonts")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FontManagerSheet(
    customFonts: List<StudioFont>,
    recentFontIds: List<String>,
    selectedFontId: String?,
    sampleText: String,
    onDismiss: () -> Unit,
    onSelectFont: (StudioFont) -> Unit,
    onImportFontsClick: () -> Unit,
    onRenameCustomFont: (StudioFont, String) -> Unit,
    onDeleteCustomFont: (StudioFont) -> Unit
) {
    var activeTab by remember { mutableStateOf(FontManagerTab.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf("All") }
    var renamingFont by remember { mutableStateOf<StudioFont?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    val previewSample = remember(sampleText) {
        sampleText.replace("\n", " ").trim().ifBlank { "PixelCraft স্টুডিও" }.take(28)
    }

    val categories = remember {
        listOf("All", "Bangla", "Impact", "Headline", "Modern", "Script", "Serif", "Mono")
    }

    val filteredFonts = remember(activeTab, customFonts, searchQuery, categoryFilter) {
        val base = when (activeTab) {
            FontManagerTab.ALL -> customFonts + FontCatalog.builtInFonts
            FontManagerTab.BUILTIN -> FontCatalog.builtInFonts
            FontManagerTab.CUSTOM -> customFonts
        }
        base.filter { font ->
            val matchesQuery = searchQuery.isBlank() ||
                font.displayName.contains(searchQuery, ignoreCase = true) ||
                font.category.contains(searchQuery, ignoreCase = true)
            val matchesCat = categoryFilter == "All" ||
                font.category.contains(categoryFilter, ignoreCase = true)
            matchesQuery && matchesCat
        }
    }

    val recentFonts = remember(recentFontIds, customFonts) {
        recentFontIds.mapNotNull { id ->
            (customFonts + FontCatalog.builtInFonts).firstOrNull { it.id == id }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Font Manager", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${FontCatalog.builtInFonts.size} built-in • ${customFonts.size} custom TTF/OTF",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = onImportFontsClick,
                        modifier = Modifier.testTag("font_manager_import_btn")
                    ) {
                        Icon(Icons.Filled.FontDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add .TTF/.OTF")
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close Font Manager")
                    }
                }
            }

            // Tabs: All / Built-in / My Fonts
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FontManagerTab.entries.forEach { tab ->
                    val label = when (tab) {
                        FontManagerTab.ALL -> "All (${FontCatalog.builtInFonts.size + customFonts.size})"
                        FontManagerTab.BUILTIN -> "Built-in (${FontCatalog.builtInFonts.size})"
                        FontManagerTab.CUSTOM -> "My Fonts (${customFonts.size})"
                    }
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(label) },
                        modifier = Modifier.testTag("font_tab_${tab.name.lowercase()}")
                    )
                }
            }

            // Search Field
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search fonts (e.g. Anton, Bangla, Script)...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("font_search_input")
            )

            // Category Filter Chips (when not on Custom-only tab)
            if (activeTab != FontManagerTab.CUSTOM) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories) { cat ->
                        FilterChip(
                            selected = categoryFilter == cat,
                            onClick = { categoryFilter = cat },
                            label = { Text(cat) }
                        )
                    }
                }
            }

            // Recently Used strip
            if (recentFonts.isNotEmpty() && searchQuery.isBlank() && categoryFilter == "All" && activeTab == FontManagerTab.ALL) {
                Text("Recently Used", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(recentFonts, key = { "rec_${it.id}" }) { rf ->
                        AssistChip(
                            onClick = { onSelectFont(rf) },
                            label = {
                                Text(
                                    text = rf.displayName,
                                    fontFamily = rf.composeFontFamily
                                )
                            }
                        )
                    }
                }
            }

            // Font List or Custom Empty State
            if (filteredFonts.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Filled.TextFields,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (activeTab == FontManagerTab.CUSTOM) {
                                "No custom fonts added yet"
                            } else {
                                "No matching fonts found"
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (activeTab == FontManagerTab.CUSTOM) {
                                "Import any .ttf or .otf font file from your device storage to use in your thumbnails and posters."
                            } else {
                                "Try clearing the search query or selecting All categories."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (activeTab == FontManagerTab.CUSTOM) {
                            Button(onClick = onImportFontsClick) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Import .TTF / .OTF Font")
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredFonts, key = { it.id }) { font ->
                        val isSelected = font.id == selectedFontId
                        Surface(
                            onClick = { onSelectFont(font) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("font_item_${font.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = previewSample,
                                        fontFamily = font.composeFontFamily,
                                        fontSize = 20.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = font.displayName,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (font.isCustom) MaterialTheme.colorScheme.secondaryContainer
                                            else MaterialTheme.colorScheme.surface
                                        ) {
                                            Text(
                                                text = if (font.isCustom) "Custom ${font.fileFormatLabel}" else font.category,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (font.isCustom) MaterialTheme.colorScheme.secondary
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                if (font.isCustom) {
                                    IconButton(
                                        onClick = {
                                            renamingFont = font
                                            renameDraft = font.displayName
                                        },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.DriveFileRenameOutline,
                                            contentDescription = "Rename Font"
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteCustomFont(font) },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.Delete,
                                            contentDescription = "Delete Custom Font",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }

                                if (isSelected) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = "Selected Font",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renamingFont?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingFont = null },
            title = { Text("Rename Custom Font") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    label = { Text("Font display name") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (renameDraft.isNotBlank()) {
                        onRenameCustomFont(target, renameDraft.trim())
                    }
                    renamingFont = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingFont = null }) { Text("Cancel") }
            }
        )
    }
}
