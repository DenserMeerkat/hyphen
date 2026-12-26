# Hyphen

<picture>
  <source srcset="assets/images/banner.jpg">
  <img alt="Hyphen — WYSIWYG Markdown editor for Compose Multiplatform" src="assets/images/banner.jpg">
</picture>

<br>

<p align="center">
  <strong>The Markdown-Native WYSIWYG Editor for Compose Multiplatform.</strong><br>
  Type Markdown, see live formatting. Copy selections as clean Markdown, and build autocomplete triggers (like @mentions) in minutes.
</p>

<p align="center">
  <a href="https://github.com/densermeerkat/hyphen/releases"><img alt="Maven Central" src="https://img.shields.io/maven-central/v/io.github.densermeerkat/hyphen?color=4CAF50&label=Maven%20Central"></a>
  <a href="https://kotlinlang.org"><img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.3.21-7F52FF?logo=kotlin&logoColor=white"></a>
  <a href="https://www.jetbrains.com/compose-multiplatform/"><img alt="Compose Multiplatform" src="https://img.shields.io/badge/Compose%20Multiplatform-1.10.1-4285F4?logo=jetpackcompose&logoColor=white"></a>
  <img alt="Platforms" src="https://img.shields.io/badge/Platforms-Android%20%7C%20Desktop%20%7C%20Web-orange">
</p>

<p align="center">
  <a href="https://densermeerkat.github.io/hyphen/"><strong>→ Try the live web demo</strong></a>
</p>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/images/demo_dark.png">
  <source media="(prefers-color-scheme: light)" srcset="assets/images/demo_light.png">
  <img alt="Hyphen editor Demo screenshot" src="assets/images/demo_light.png" width="100%">
</picture>

---

## Features

### ✍️ Instant Inline Markdown Rendering

Type Markdown syntax directly and watch it convert as you write — no mode switching or preview pane required.

| Syntax                  | Style                |
|-------------------------|----------------------|
| `**text**` / `__text__` | **Bold**             |
| `*text*` / `_text_`     | _Italic_             |
| `<u>text</u>`           | Underline            |
| `[text](url)` / URL     | [Link](url)          |
| `` `text` ``            | `Inline code`        |
| `~~text~~`              | ~~Strikethrough~~    |
| `==text==`              | Highlight            |
| `# ` at line start      | Heading 1            |
| `## ` at line start     | Heading 2            |
| `### ` at line start    | Heading 3            |
| `#### ` at line start   | Heading 4            |
| `##### ` at line start  | Heading 5            |
| `###### ` at line start | Heading 6            |
| `- ` at line start      | Bullet list          |
| `1. ` at line start     | Ordered list         |
| `> ` at line start      | Blockquote           |
| `- [ ] ` at line start  | Checkbox (unchecked) |
| `- [x] ` at line start  | Checkbox (checked)   |
| `[text](scheme:id)`    | Mention              |
| ```` ```lang ```` ... ```` ``` ```` | Fenced code block    |
| `---` / `***` / `___`   | Horizontal rule      |

### 📋 Zero-Loss Markdown Clipboard

Visual selections automatically serialize to standard Markdown on copy. Paste formatted content directly into Obsidian, GitHub, or Slack.

To bypass serialization programmatically, use [`LocalHyphenRawClipboard`](#bypassing-markdown-clipboard-serialization) to access the raw system clipboard directly.

### ⌨️ Keyboard Shortcuts

Full hardware keyboard support on Desktop and Web:

| Shortcut                 | Action                          |
|--------------------------|---------------------------------|
| `Ctrl / Cmd + B`         | Toggle bold                     |
| `Ctrl / Cmd + I`         | Toggle italic                   |
| `Ctrl / Cmd + U`         | Toggle underline                |
| `Ctrl / Cmd + Shift + S` / `Shift + X` / `Alt + X` | Toggle strikethrough |
| `Ctrl / Cmd + Shift + H` | Toggle highlight                |
| `Ctrl / Cmd + Space`     | Clear all styles on selection   |
| `Ctrl / Cmd + 1–6`       | Toggle Heading 1–6              |
| `Ctrl / Cmd + Enter`     | Toggle checkbox on current line |
| `Ctrl / Cmd + K`         | Toggle link on selection        |
| `Ctrl / Cmd + Z`         | Undo                            |
| `Ctrl / Cmd + Y` / `Shift + Z` | Redo                      |

### ↩️ Granular Undo & Redo History

Saves state snapshots at word boundaries, clipboard actions, and markdown conversions. The redo history is preserved across both toolbar toggles and programmatic changes.

### 🏷️ Trigger-Based Autocomplete Framework

Define triggers like `@` or `#` to invoke suggestions menu with built-in hardware keyboard arrow/enter key synchronization, hover cards, and context dropdowns.

---

## Installation

### Using `libs.versions.toml` (recommended)

Add the version and library entry to your version catalog:

**`gradle/libs.versions.toml`**

```toml
[versions]
hyphen = "0.7.1-alpha03"

[libraries]
hyphen = { group = "io.github.densermeerkat", name = "hyphen", version.ref = "hyphen" }
```

Then reference it in your shared module:

**`shared/build.gradle.kts`**

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.hyphen)
        }
    }
}
```

Or directly in `commonMain.dependencies`: `implementation("io.github.densermeerkat:hyphen:0.7.1-alpha03")`.

## Quick Start

```kotlin
val state = rememberHyphenTextState(
    initialText = "**Hello**, *Hyphen*!"
)

HyphenTextField(
    state = state,
    label = { Text("Notes") },
)

// Read the result at any time
val markdown = state.toMarkdown()
```

---

## Choosing an Editor Component

Hyphen ships two editor composables. Use whichever fits your design:

### `HyphenBasicTextEditor`

A thin wrapper around `BasicTextField` with no decoration. Use this when you control the layout yourself or want full design freedom.

```kotlin
HyphenBasicTextEditor(
    state = state,
    modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
    textStyle = TextStyle(
        fontSize = 16.sp,
        color = MaterialTheme.colorScheme.onSurface,
    ),
    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
    onMarkdownChange = { markdown -> /* sync to ViewModel */ },
)
```

### `HyphenTextField` _(Material 3)_

Wraps `HyphenBasicTextEditor` inside a standard Material3 filled text field decorator — labels, placeholder, leading/trailing icons, supporting text, and error state all work out of the box.

```kotlin
HyphenTextField(
    state = state,
    label = { Text("Notes") },
    placeholder = { Text("Start typing…") },
    trailingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
    supportingText = { Text("Markdown supported") },
    modifier = Modifier.fillMaxWidth(),
)
```

Both composables accept the same `styleConfig`, `interactions`, `triggerPopup`, `onTextChange`, `onMarkdownChange`, `layoutDirection`, and `clipboardLabel` parameters. The Material3 variant additionally accepts `colors`, `shape`, `labelPosition`, `contentPadding`, and all standard decoration slots.

---

## 🌐 Right-to-Left (RTL) & Bi-directional (Bidi) Support

Hyphen supports Right-to-Left (RTL) languages (Arabic, Hebrew, Persian):

```kotlin
// Inherit direction from local context (Default)
HyphenBasicTextEditor(
    state = state,
)

// Explicit direction override
HyphenBasicTextEditor(
    state = state,
    layoutDirection = LayoutDirection.Rtl,
)
```

---

## Usage

### Toolbar buttons — keeping focus on Desktop & Web

On Desktop and Web, clicking a button moves keyboard focus away from the editor. This causes the text selection to be lost before the style toggle runs. Fix this by adding `focusProperties { canFocus = false }` to every toolbar button so focus never leaves the editor when a button is tapped:

```kotlin
IconToggleButton(
    checked = state.hasStyle(MarkupStyle.Bold),
    onCheckedChange = { state.toggleStyle(MarkupStyle.Bold) },
    modifier = Modifier.focusProperties { canFocus = false }, // ← required on Desktop & Web
) {
    Icon(Icons.Default.FormatBold, contentDescription = "Bold")
}
```

This applies to any clickable element in your toolbar — `IconButton`, `Button`, `IconToggleButton`, etc.

### Custom style config

```kotlin
HyphenBasicTextEditor(
    state = state,
    styleConfig = HyphenStyleConfig.system {
        inline = inline.copy(bold = SpanStyle(fontWeight = FontWeight.ExtraBold, color = Color(0xFF1A73E8)))
        code = code.copy(showLanguagePicker = true)
        blockquote = blockquote.copy(backgroundColor = Color.Gray.copy(alpha = 0.08f))
        indentSpaces = 4
    },
)
```

### Programmatic control

```kotlin
// Load new Markdown content (resets undo history)
state.setMarkdown("# New content\n\nHello!")

// Load large Markdown content asynchronously off the main thread
coroutineScope.launch {
    state.setMarkdownAsync(largeMarkdownContent)
}

// Toggle formatting from a custom button
Button(onClick = { state.toggleStyle(MarkupStyle.Bold) }) { Text("B") }

// Remove all inline formatting from the current selection
Button(onClick = { state.clearAllStyles() }) { Text("Clear") }

// Undo / redo
state.undo()
state.redo()
```

### Mentions & Autocomplete

Hyphen supports trigger-based autocomplete and interaction for mentions (such as @users), hashtags (such as #features), or custom template variables.

#### 1. Define Triggers

Configure the triggers and the Markdown schemes they map to. Triggers are completely optional and can be defined at initialization:

```kotlin
val triggers = listOf(
    TriggerConfig(trigger = "@", scheme = "user"),
    TriggerConfig(trigger = "#", scheme = "tag")
)

// Triggers can be optionally passed directly to rememberHyphenTextState
val state = rememberHyphenTextState(triggerConfigs = triggers)
```

#### 2. Configure Interactions

Use `interactions` (`HyphenInteractions` or the `hyphenInteractions { ... }` DSL) to handle taps, long-presses, hover cards, overlays, and link editing with typed scopes (`HyphenLinkScope`, `HyphenMentionScope`, `HyphenInlineCodeScope`, `HyphenPassthroughScope`, `HyphenGenericSpanScope`):

```kotlin
HyphenTextField(
    state = state,
    interactions = hyphenInteractions {
        links = links.copy(
            onTap = { link ->
                // link.displayText, link.url, link.inputDevice, link.overlappingSpans, link.anchor
                if (link.inputDevice == SpanInputDevice.Touch) {
                    sheetLink = link
                    true
                } else {
                    false // fall through to default follow / popover behavior
                }
            },
            hoverContent = { link ->
                Surface(tonalElevation = 6.dp, shape = MaterialTheme.shapes.medium) {
                    Text("${link.displayText} → ${link.url}", Modifier.padding(8.dp))
                }
            },
        )
        mentions = mentions.copy(
            onTap = { mention ->
                println("Tapped ${mention.scheme}: ${mention.displayText} (id=${mention.id})")
                mention.isReadOnly
            },
            overlayContent = { mention ->
                HyphenSpanPopover(onDismiss = { mention.dismiss() }) {
                    Surface(tonalElevation = 6.dp, shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.padding(8.dp)) {
                            Text("${mention.displayText} (${mention.id})")
                            TextButton(onClick = { mention.delete() }) { Text("Remove") }
                        }
                    }
                }
            },
        )
        inlineCode = inlineCode.copy(
            onLongPress = { code -> code.copyCode(); true },
        )
    },
    triggerPopup = { triggerState ->
        MySuggestionMenu(
            query = triggerState.query,
            onSelected = { item ->
                state.completeMention(id = item.id, display = item.display, trigger = triggerState)
            }
        )
    }
)
```

#### 3. Keyboard Navigation & Auto-Completion

When an autocomplete trigger is active, the editor automatically intercepts and routes arrow keys (`Up`/`Down`) and the `Enter` key to coordinate suggestion selection.
* Watch `state.suggestionSelectedIndex`, `state.suggestionCount`, and `state.suggestionSelectionRequested` to control your suggestions popup.
* Call `state.completeMention(id, display)` to insert a completed mention, which replaces the active query and registers a `MarkupStyle.Mention` style range.
* Use `state.insertMention(display, scheme, id)` to programmatically insert a formatted mention at the current cursor index.

> [!TIP]
> Hyphen includes a built-in `TriggerSuggestions` composable that handles standard Material3 list styling and keyboard selection synchronization for you out-of-the-box. Check the sample project for a full demonstration.

### Reactive observation

```kotlin
// Callback — fires on every text or formatting change
HyphenBasicTextEditor(
    state = state,
    onMarkdownChange = { markdown -> viewModel.onContentChanged(markdown) },
)

// Flow — collect anywhere, debounce freely
viewModelScope.launch {
    state.markdownFlow
        .debounce(500)
        .collect { markdown -> repository.save(markdown) }
}
```

### Bypassing Markdown clipboard serialization

Hyphen intercepts every `Clipboard.setClipEntry()` call made from within the editor. When there is an active selection it replaces whatever you wrote with the Markdown-serialized form of that selection. This is the right behaviour for a user pressing **Ctrl+C**, but not for a programmatic action like "Copy link URL" that is triggered from a context menu while the link text happens to be selected.

Use `LocalHyphenRawClipboard` to access the original, unintercepted system clipboard:

```kotlin
import com.denser.hyphen.ui.LocalHyphenRawClipboard

@Composable
fun LinkContextMenu(url: String, onDismiss: () -> Unit) {
    // Always falls through to the real system clipboard, ignoring any editor selection
    val rawClipboard = LocalHyphenRawClipboard.current
    val scope = rememberCoroutineScope()

    DropdownMenuItem(
        text = { Text("Copy URL") },
        onClick = {
            scope.launch {
                rawClipboard?.setClipEntry(
                    ClipEntry(ClipData.newPlainText("URL", url))
                )
            }
            onDismiss()
        }
    )
}
```

`LocalHyphenRawClipboard.current` is `null` when the composable is rendered outside a `HyphenBasicTextEditor`. Fall back to `LocalClipboard.current` if you need to handle both cases:

```kotlin
val clipboard = LocalHyphenRawClipboard.current ?: LocalClipboard.current
```

> [!IMPORTANT]
> On **Android**, `LocalHyphenRawClipboard` is **essential** for any custom clipboard write originating from inside the editor. Android has no alternative clipboard path — all `setClipEntry()` calls go through `LocalClipboard`, which Hyphen intercepts. If the editor has an active selection at the time (e.g. because a long-press on a link both selects it and opens a context menu), your custom value will be silently replaced with the Markdown-serialized selection unless you use `LocalHyphenRawClipboard`.
>
> On Desktop and Web the interception follows the same pattern but there are additional native clipboard APIs available as fallbacks.

---

## API Reference

### `HyphenBasicTextEditor`

| Parameter           | Type                        | Default                       | Description                                                                                     |
|:--------------------|:----------------------------|:------------------------------|:------------------------------------------------------------------------------------------------|
| `state`             | `HyphenTextState`           | **Required**                  | Holds text content, spans, selection, and undo/redo history.                                    |
| `modifier`          | `Modifier`                  | `Modifier`                    | Applied to the underlying `BasicTextField`.                                                     |
| `enabled`           | `Boolean`                   | `true`                        | When `false`, the field is neither editable nor focusable.                                      |
| `readOnly`          | `Boolean`                   | `false`                       | When `true`, the field cannot be modified but can be focused and copied.                        |
| `textStyle`         | `TextStyle`                 | `TextStyle(fontSize = 16.sp)` | Typographic style applied to the visible text.                                                  |
| `styleConfig`       | `HyphenStyleConfig`         | `HyphenStyleConfig.system()`  | Visual appearance of each `MarkupStyle`, presets, pills, dividers, and code cards.               |
| `interactions`      | `HyphenInteractions`        | `HyphenInteractions()`        | Unified interaction config for links, mentions, inline code, passthrough blocks, and general spans (`hyphenInteractions { ... }`). |
| `triggerPopup`      | `@Composable (TriggerState) -> Unit` | `{}`                 | Composable content shown in a popup when a trigger is active.                                   |
| `showDefaultSuggestionsPopup` | `Boolean`                 | `true`                        | Shows the built-in default suggestions popup when an autocomplete trigger is active.            |
| `keyboardOptions`   | `KeyboardOptions`           | Sentences, no autocorrect     | Software keyboard options.                                                                      |
| `lineLimits`        | `TextFieldLineLimits`       | `TextFieldLineLimits.Default` | Single-line or multi-line behaviour.                                                            |
| `scrollState`       | `ScrollState`               | `rememberScrollState()`       | Controls vertical or horizontal scroll of the field content.                                    |
| `interactionSource` | `MutableInteractionSource?` | `null`                        | Hoist to observe focus, hover, and press interactions externally.                               |
| `cursorBrush`       | `Brush`                     | `SolidColor(textStyle.color)` or adaptive dark/light | Brush used to paint the cursor (`#E6EDF3` dark / `#1F2328` light when `textStyle.color` is unspecified). |
| `decorator`         | `TextFieldDecorator?`       | `null`                        | Optional decorator for external visual styling.                                                 |
| `onTextLayout`      | `(Density.(...) -> Unit)?`  | `null`                        | Callback invoked on every text layout recalculation.                                            |
| `clipboardLabel`    | `String`                    | `"Markdown Text"`             | Label attached to clipboard entries on copy/cut.                                                |
| `horizontalPadding` | `Dp`                        | `8.dp`                        | Internal horizontal padding required to draw blockquote background and bar without text overlap. |
| `layoutDirection`   | `LayoutDirection?`          | `null`                        | Optional `LayoutDirection` override; inherits `LocalLayoutDirection.current` when `null`.       |
| `onTextChange`      | `((String) -> Unit)?`       | `null`                        | Callback invoked whenever the plain text changes.                                               |
| `onMarkdownChange`  | `((String) -> Unit)?`       | `null`                        | Callback invoked whenever text or formatting changes, providing the serialized Markdown string. |

### `HyphenTextField` *(Material 3)*

`HyphenTextField` inherits all parameters from [`HyphenBasicTextEditor`](#hyphenbasictexteditor) while adding standard Material3 `TextField` decoration parameters:

| Parameter           | Type                        | Default                       | Description                                                                                     |
|:--------------------|:----------------------------|:------------------------------|:------------------------------------------------------------------------------------------------|
| `labelPosition`     | `TextFieldLabelPosition`    | `Attached()`                  | Controls label placement (attached vs above).                                                   |
| `label`             | `@Composable (() -> Unit)?` | `null`                        | Optional label composable.                                                                      |
| `placeholder`       | `@Composable (() -> Unit)?` | `null`                        | Optional placeholder composable shown when field is empty.                                      |
| `leadingIcon`       | `@Composable (() -> Unit)?` | `null`                        | Optional icon composable at start of field.                                                     |
| `trailingIcon`      | `@Composable (() -> Unit)?` | `null`                        | Optional icon composable at end of field.                                                       |
| `prefix`            | `@Composable (() -> Unit)?` | `null`                        | Optional prefix composable before input text.                                                   |
| `suffix`            | `@Composable (() -> Unit)?` | `null`                        | Optional suffix composable after input text.                                                    |
| `supportingText`    | `@Composable (() -> Unit)?` | `null`                        | Optional helper or error text below field.                                                      |
| `isError`           | `Boolean`                   | `false`                       | Error state flag.                                                                               |
| `shape`             | `Shape`                     | `TextFieldDefaults.shape`     | Shape of filled container.                                                                      |
| `colors`            | `TextFieldColors`           | `TextFieldDefaults.colors()`  | Color mapping across states.                                                                    |
| `contentPadding`    | `PaddingValues`             | `contentPaddingWithoutLabel()`| Outer decoration padding (automatically adjusts for `horizontalPadding`).                       |

### `HyphenTextState`

| Property / Method             | Type / Return               | Description                                                                                |
|:------------------------------|:----------------------------|:-------------------------------------------------------------------------------------------|
| `textFieldState`              | `TextFieldState`            | The underlying Compose foundation state driving the editor.                                |
| `text`                        | `String`                    | Plain text with all Markdown syntax stripped.                                              |
| `selection`                   | `TextRange`                 | Current cursor position or selected range.                                                 |
| `spans`                       | `List<MarkupStyleRange>`    | Snapshot-observable list of active formatting spans.                                       |
| `pendingOverrides`            | `Map<MarkupStyle, Boolean>` | Transient style intent applied to the next typed characters.                               |
| `canUndo` / `canRedo`         | `Boolean`                   | `true` if undo/redo actions are available in the history stack.                            |
| `activeLinkForEditing`        | `MarkupStyleRange?`         | The link span currently being edited (`private set`; use `editLink(span)` / `dismissLinkEdit()` or `interactions.links.editDialogContent`). |
| `activeSpanInteraction`       | `SpanInteractionRequest?`   | The span currently showing an active overlay, or opened via `openSpanInteraction(...)`.    |
| `isFocused`                   | `Boolean`                   | Whether the text field currently has input focus.                                          |
| `triggerConfigs`              | `List<TriggerConfig>`       | Active autocomplete trigger configurations (e.g. `@` or `#`).                              |
| `activeTrigger`               | `TriggerState?`             | The current active trigger being typed by the user, if any.                                |
| `suggestionSelectedIndex`     | `Int`                       | The index of the currently highlighted suggestion in the autocomplete menu.                |
| `suggestionCount`             | `Int`                       | Total number of suggestions currently available (must be set by the custom menu).          |
| `suggestionSelectionRequested`| `Boolean`                   | Set to `true` when Enter is pressed on an active trigger to request selection completion.  |
| `toggleStyle(style)`          | `Unit`                      | Toggles an inline or block style on the current selection.                                 |
| `toggleCheckbox(index?)`      | `Unit`                      | Toggles the checked/unchecked state of checkboxes in the selection or at a specific index. |
| `clearAllStyles()`            | `Unit`                      | Removes all inline formatting from the selection; suppresses at cursor.                    |
| `toggleLink()`                | `Unit`                      | Wraps selection in a link, or opens an existing link at the cursor for editing.            |
| `updateLink(span, text, url)` | `Unit`                      | Updates an existing link's display text and URL.                                           |
| `updateCodeFenceLanguage(span, newLanguage)` | `Unit`       | Updates the info-string language of a fenced code block while preserving cursor/selection. |
| `isInCodeBlock()`             | `Boolean`                   | `true` if the current selection lies within a fenced code block.                           |
| `toggleCodeBlock()`           | `Unit`                      | Wraps selected line(s) in a fenced code block, or unwraps the enclosing code block.        |
| `completeMention(id, display, triggerEnd?, trigger?)` | `Unit`       | Completes the active trigger, replacing the query with a formatted mention span.           |
| `dismissActiveTrigger()`      | `Unit`                      | Clears the currently active trigger state, dismissing suggestions popups.                  |
| `activateTrigger(config, query)` | `Unit`                   | Programmatically activates an autocomplete trigger at the current cursor position.          |
| `insertText(value)`           | `Unit`                      | Programmatically inserts text at the current cursor, running full Markdown/trigger checks.  |
| `insertMention(display, scheme, id)` | `Unit`              | Programmatically inserts a formatted mention at the current cursor position.               |
| `hasStyle(style)`             | `Boolean`                   | `true` if the style is active at the current selection or cursor.                          |
| `isStyleAt(index, style)`     | `Boolean`                   | Point query against the span list (ignores selection / overrides).                         |
| `clearPendingOverrides()`     | `Unit`                      | Resets transient typing intent.                                                            |
| `undo()` / `redo()`           | `Unit`                      | Navigates the undo / redo history stack.                                                   |
| `toMarkdown(start?, end?)`    | `String`                    | Serializes content (or a substring range) to a Markdown formatted string.                  |
| `setMarkdown(markdown)`       | `Unit`                      | Replaces all content programmatically, parses it, and resets history.                      |
| `setMarkdownAsync(markdown)`  | `Unit` (suspend)            | Same as `setMarkdown`, but runs heavy parsing on `Dispatchers.Default` for large files.    |
| `markdownFlow`                | `Flow<String>`              | Emits the serialized Markdown string on every text or formatting change.                   |

Span helpers: `textOf(span)`, `markdownOf(span)`, `removeSpan(span)`, `editLink(span)`, `dismissLinkEdit()`, `openSpanInteraction(...)`, `dismissSpanInteraction()`, `replaceSpanText(span, replacement, keepStyle)`, and `replaceMention(span, newDisplay, newScheme, newId)`.

### Queries & Stats Extensions (`HyphenTextState`)

| Function                                | Return                   | Description                                                                                 |
|:----------------------------------------|:-------------------------|:--------------------------------------------------------------------------------------------|
| `mentions(scheme?)`                     | `List<MarkupStyleRange>` | Completed mention spans (excluding active trigger drafts), optionally filtered by scheme.  |
| `links()`                               | `List<MarkupStyleRange>` | All link spans, sorted by start.                                                            |
| `headings(levels?)`                     | `List<MarkupStyleRange>` | Heading spans whose level (`1..6`) is in `levels`, sorted by start.                         |
| `checkboxes(checked?)`                  | `List<MarkupStyleRange>` | Checkbox spans filtered by `checked` (`null` returns both), sorted by start.                |
| `plainText()`                           | `String`                 | Plain text without block prefixes, code fence markers, or horizontal rules.                 |
| `characterCount(includeWhitespace?)`    | `Int`                    | Character count of `plainText()`, excluding `\n`.                                           |
| `wordCount()`                           | `Int`                    | Whitespace-delimited word count of `plainText()`.                                           |
| `lineCount()`                           | `Int`                    | Line count of `plainText()` (`0` when empty).                                               |
| `documentStats()`                       | `HyphenDocumentStats`    | Single-pass snapshot of character, word, line, mention, link, heading, and checkbox counts. |

### `HyphenStyleConfig`

Hyphen ships adaptive light/dark presets (`HyphenStyleConfig.system()`, `.light()`, `.dark()`, `.fromColors(...)`) with a `@HyphenStylesDsl` override block and grouped sub-configs:

| Group | Type | Key Options |
|---|---|---|
| `inline` | `InlineStyles` | `bold`, `italic`, `underline`, `strikethrough`, `highlight`, `highlightPill: PillStyle?` |
| `headings` | `HeadingStyles` | `h1`..`h6` (relative `em` multipliers by default: `1.4.em`, `1.27.em`, `1.13.em`, `1.0.em`) |
| `code` | `CodeStyles` | `inlineStyle`, `inlinePill`, `blockStyle`, `blockBackground`, `blockCornerRadius`, `fenceMarkerColor`, `showLanguagePicker`, `showCopyButton`, `languages`, `chipStyle`, `highlighter` |
| `blockquote` | `BlockquoteStyle` | `textStyle`, `barColor`, `barWidth`, `barCornerRadius`, `backgroundColor` (`Color.Gray.copy(alpha = 0.08f)` by default), `cornerRadius` |
| `lists` | `ListStyles` | `bullet` (`BulletListStyle`), `ordered` (`OrderedListStyle`), `checkbox` (`CheckboxStyle`) |
| `divider` | `DividerStyle` | `color`, `thickness`, `revealedTextColor`, `lineStyle` (`Solid`/`Dashed`/`Dotted`), `horizontalInset`, `pathEffect` (`---` is hidden at rest and revealed in place of the rule when cursor/selection touches that line) |
| `link` | `SpanStyle` | Default link text style (color + underline) |
| `mentions` | `MentionStyles` | `default`, `defaultPill`, `byScheme`, `pillsByScheme` |
| `indentSpaces` | `Int` | Spaces inserted/removed per `Tab` / `Shift+Tab` indent step (default `2`) |

Defaults include rounded pills for inline code and highlight (mention pills are opt-in via `mentions.defaultPill` / `mentions.pillsByScheme`), full-width rounded code cards with auto-hidden closed fences, a language dropdown (`state.updateCodeFenceLanguage(...)`) and `Copy` button, pluggable `CodeHighlighter` support, and GitHub-style blockquote bars.

Customize code block chrome via `interactions = hyphenInteractions { codeBlock = codeBlock.copy(...) }`:

```kotlin
HyphenBasicTextEditor(
    state = state,
    styleConfig = HyphenStyleConfig.system {
        code = code.copy(
            chipStyle = CodeChipStyle(shape = RoundedCornerShape(6.dp)),
            highlighter = CodeHighlighter { code, language ->
                // Plug dev.snipme:highlights, tree-sitter, a custom lexer,
                // or return anAnnotatedString.toCodeHighlights()
                emptyList()
            },
        )
    },
    interactions = hyphenInteractions {
        codeBlock = codeBlock.copy(
            footerStart = { scope -> Text("${scope.lineCount} lines", fontSize = 11.sp) },
            headerEnd = { scope -> CodeLanguagePicker(scope) },
            footerEnd = { scope -> CodeCopyButton(scope, label = "Copy code") },
        )
    },
)
```

### `HyphenInteractions` & Typed Scopes

Build a `HyphenInteractions` via constructor or `hyphenInteractions { ... }` DSL. Set `links = links.copy(defaultUi = false)` for headless link handling.

- **`HyphenSpanScope`** (base): `span`, `style`, `displayText`, `rawMarkdown`, `range`, `overlappingSpans`, `trigger`, `inputDevice`, `isReadOnly`, `anchor` (`bounds`, `boundsInRoot`, `boundsInWindow`, `tapOffset`, `layoutDirection`), `state`, `dismiss()`, `openOverlay()`, `copy(text, label)`, `replaceText(newText, keepStyle)`, `removeStyle()`, and `delete()`.
- **`HyphenLinkScope`**: adds `url`, `follow()`, `edit()`, `update(newText, newUrl)`, `unlink()`, and `copyUrl()`.
- **`HyphenMentionScope`**: adds `id`, `scheme`, `originalDisplay`, `replaceMention(newDisplay, newScheme, newId)`, and `copyId()`.
- **`HyphenInlineCodeScope`**: adds `code` and `copyCode()`.
- **`HyphenPassthroughScope`**: adds `kind: PassthroughKind` and `copyRaw()`.
- **`HyphenGenericSpanScope`**: covers remaining formatting/heading spans via `other` or `onEvent`.

Only `links` are active out of the box; `mentions`, `inlineCode`, `passthrough`, and `other` stay passive until you register a handler or `onEvent`.

Use `HyphenLinkActions(scope, onDismiss = ...)` to embed the built-in link actions inside a `HyphenSpanPopover`, a Material 3 `ModalBottomSheet`, or a custom dialog, and `HyphenSpanPopover(onDismiss, focusable)` for scroll-tracked, span-anchored popovers.

### `TriggerSuggestions`

Built-in Material 3 helper popup for displaying autocomplete items and managing selection index synchronization.

```kotlin
TriggerSuggestions(
    state = state,
    trigger = triggerState,
    items = listOf(
        SuggestionItem(id = "alice", display = "Alice"),
        SuggestionItem(id = "bob", display = "Bob")
    ),
    onSelect = { item ->
        state.completeMention(id = item.id, display = item.display, trigger = triggerState)
    }
)
```

#### `SuggestionItem`

| Property | Type | Default | Description |
|:---|:---|:---|:---|
| `id` | `String` | **Required** | The unique identifier of the target entity. |
| `display` | `String` | **Required** | The text displayed in the suggestion list and inserted into the editor. |
| `subtitle` | `String?` | `null` | Optional descriptive label displayed below the main text. |
| `icon` | `@Composable (() -> Unit)?` | `null` | Optional leading composable slot (e.g. user avatar or icon). |

### `MarkupStyle`

```kotlin
// Inline styles
MarkupStyle.Bold
MarkupStyle.Italic
MarkupStyle.Underline
MarkupStyle.Strikethrough
MarkupStyle.InlineCode
MarkupStyle.Highlight

// Heading styles
MarkupStyle.H1
MarkupStyle.H2
MarkupStyle.H3
MarkupStyle.H4
MarkupStyle.H5
MarkupStyle.H6

// Block styles
MarkupStyle.BulletList
MarkupStyle.OrderedList
MarkupStyle.Blockquote
MarkupStyle.CheckboxUnchecked
MarkupStyle.CheckboxChecked
MarkupStyle.Passthrough

// Mention style
MarkupStyle.Mention(display, scheme, id)
```

### `BulletListStyle`, `OrderedListStyle` & `CheckboxStyle`

`HyphenStyleConfig.lists` (`ListStyles`) groups `bullet`, `ordered`, and `checkbox`:

| Type | Property | Type | Default | Description |
|---|---|---|---|---|
| `BulletListStyle` | `prefixStyle` | `SpanStyle?` | `null` | Applied to the marker (`- `, `* `, or `• `). |
| `BulletListStyle` | `contentStyle` | `SpanStyle?` | `null` | Applied to the text after the marker. |
| `BulletListStyle` | `marker` | `Char?` | `'•'` | Optional 1:1 visual replacement for `-` / `*` (pass `null` for raw `-` / `*`). Stored Markdown stays `- ` / `* `. |
| `OrderedListStyle` | `prefixStyle` | `SpanStyle?` | `null` | Applied to the marker (`1. `). |
| `OrderedListStyle` | `contentStyle` | `SpanStyle?` | `null` | Applied to the text after the marker. |
| `CheckboxStyle` | `checkedText` | `SpanStyle?` | Strikethrough | Label text style for checked items. |
| `CheckboxStyle` | `uncheckedText` | `SpanStyle?` | `null` | Label text style for unchecked items. |
| `CheckboxStyle` | `colors` | `CheckboxColors?` | `null` | Optional Material 3 colors override for the default checkbox. |
| `CheckboxStyle` | `scale` | `Float` | `0.85f` | Scale multiplier relative to editor font size. |
| `CheckboxStyle` | `content` | `(@Composable (Boolean, Boolean) -> Unit)?` | `null` | Optional custom composable inside the scroll-safe tap target. |

### `BlockquoteStyle`

Controls the left pill bar, text style, and optional background highlight of blockquotes.

| Property | Type | Default | Description |
|---|---|---|---|
| `textStyle` | `SpanStyle` | `SpanStyle()` (muted in presets) | Style applied to blockquote text (raw default `SpanStyle()`; muted in `light()`/`dark()`/`system()`). |
| `barColor` | `Color` | `Color.Gray.copy(alpha = 0.4f)` | Color of the vertical bar (mirrors in RTL). |
| `barWidth` | `Dp` | `4.dp` | Thickness of the vertical bar. |
| `barCornerRadius` | `Dp` | `2.dp` | Corner radius of the vertical bar. |
| `backgroundColor` | `Color` | `Color.Gray.copy(alpha = 0.08f)` | Optional background highlight color. |
| `cornerRadius` | `Dp` | `4.dp` | Corner radius of the optional background highlight. |

---

## Supported Platforms

| Platform      | Status     |
|---------------|------------|
| Android       | ✅          |
| Desktop (JVM) | ✅          |
| Web (WasmJS)  | ✅          |
| Web (JS / IR) | ✅          |
| iOS           | 🚧 Planned |
