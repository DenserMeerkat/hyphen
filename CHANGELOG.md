## [0.8.1-alpha01] - 2026-12-27

### ✨ Added
* **External History API**: Added `HyphenSnapshot`, `historyEnabled`, `onCheckpoint`, `onUndo`, `onRedo`, `snapshot()`, `restore()`, and `clearHistory()` for host-managed global undo/redo stacks.
* **Horizontal Rule Insertion**: Added `HyphenTextState.insertHorizontalRule()` with Setext H2 blank-line protection.

### ⚡ Improved
* **Large-Document Performance**: Reduced typing latency, allocation churn, and recomposition across code block chrome culling, inline content layout, span painters, visual transforms, incremental parsing, trigger scanning, and Markdown serialization.

---

## [0.8.0-alpha01] - 2026-12-26

### ✨ Added
* **AST Parser**: Replaced regex parsing with a GFM-aware AST engine (`#6`).
* **Code Blocks & Dividers**: Interactive code cards (language picker, copy, highlighting, `toggleCodeBlock()`) (`#16`) and `DividerStyle` rules.
* **Span Interactions**: `HyphenInteractions` DSL, typed scopes, and `HyphenSpanPopover`.
* **Queries & Stats**: `mentions()`, `links()`, `headings()`, `checkboxes()`, `plainText()`, counts, and `documentStats()`.
* **List & Checkbox Styles**: Default `'•'` bullet marker and customizable `CheckboxStyle` (`#14`).

### ⚠️ Breaking
* **Style & Interaction APIs**: Grouped `HyphenStyleConfig` presets (`system`/`light`/`dark`), replaced `ListItemStyle` with `BulletListStyle` / `OrderedListStyle` / `CheckboxStyle`, and replaced legacy link/mention configs with `HyphenInteractions`.

### 🛠️ Fixed
* **Triggers & Shortcuts**: Fixed repeated unclosed triggers (`##tag`, `@@user`) (`#17`), added `Ctrl/Cmd+Shift+Enter`, and tightened modifier guards.

---

## [0.7.1-alpha03] - 2026-11-20

### 🛠️ Fixed
* **Block Formatting While Typing**: Fixed block styling and visual transformations on other lines disappearing while typing.
* **Android Clipboard Loop**: Fixed an infinite rewrite loop when copying formatted text on Android.

---

## [0.7.1-alpha02] - 2026-10-01

### 🛠️ Fixed
* **Android Clipboard Crash (CMP 1.12+)**: Fixed crash (`IllegalArgumentException`) occurring when opening the text selection toolbar after selecting text on Compose Multiplatform 1.12+.
* **IME Composition Underline Offset**: Fixed text input underline improperly shifting when keyboards insert a word followed by a space.
* **Multilingual Character Composition**: Fixed IME characters not properly composing and grouping into complex glyphs and syllables during text input.
* **Mention Preservation**: Fixed completed mentions inadvertently disappearing on non-deletion text changes or replacements nearby.

---

## [0.7.1-alpha01] - 2026-09-15

### ✨ Added
* **Passthrough Spans**: Added `MarkupStyle.Passthrough` for fenced code blocks, tables, images, and horizontal rules. Unsupported elements are now preserved byte-for-byte during serialization and rendered with dimmed monospace styling.
* **Asynchronous Markdown Loading**: Added `setMarkdownAsync(markdown: String)` suspend function to allow background thread (`Dispatchers.Default`) parsing of large documents before dispatching state mutations to the Compose main thread.

### ⚡ Performance
* **Line-Scoped Interactive Parsing**: Markdown processing during interactive single-character typing is now scoped to the affected line only, reducing per-keystroke parse time from ~210ms to ~0.01ms on 50k character documents.
* **Serialized Markdown Caching**: `HyphenTextState.toMarkdown()` now caches its serialized output, invalidating atomically only when text or spans mutate.
* **Memoized Offset Mapping**: Cached `toVisual` lookups during Compose layout and drawing passes, converting O(N²) per-recomposition span scanning into O(N).
* **Line-Scoped NBSP Normalization**: Restricted non-breaking space line-end scans to the edited line range rather than scanning the full document buffer.

---

## [0.7.0-alpha01] - 2026-07-30

### 🚀 Added
* **RTL Support**: Added right-to-left layout direction support across text editing, formatting, and UI elements.

### 🛠️ Fixed
* **Smart Enter Cursor Boundary**: Ensured smart enter is bypassed when pressing Enter while cursor is positioned at or before line/list prefixes.

### 🎨 Refactored
* **Sample App Enhancements**: Expanded sample application with additional layout and styling configuration options.

---

## [0.6.0-alpha05] - 2026-07-26

### 🛠️ Fixed
* **List Style in Checkbox Content**: Fixed issue where checkbox lines starting with `- [ ]` or `- [x]` incorrectly generated `BulletList` markup spans alongside checkbox spans.

---

## [0.6.0-alpha04] - 2026-07-26

### 🚀 Added
* **Indentation Support**: Added Tab / Shift+Tab indentation support and smart enter continuation for checklists, bullet lists, and ordered lists.
* **Checkbox Overlay Alignment**: Synchronized interactive checkbox UI overlays with text indentation levels.
* **Configurable Indent Width**: Added `indentSpaces` parameter to `HyphenStyleConfig`.

### 🛠️ Fixed
* **Textfield Padding**: Resolved textfield padding inconsistency in `HyphenBasicTextEditor` and `HyphenTextField`.
* **Selection Improvements**: Improved text selection bounds handling and context menu behavior.

---

## [0.6.0-alpha03] - 2026-07-09

### 🛠️ Fixed
* **Mobile Smart Enter:** Improved soft enter detection using `buffer.changes` to work reliably with complex IME/composition updates on mobile software keyboards.
* **Heading Toggle & State:** Resolved UI state inconsistency for active heading toggles at start-of-line boundaries and fixed pending override issues.
* **Text Field Padding:** Introduced a customizable `horizontalPadding` parameter in `HyphenBasicTextEditor` and `HyphenTextField` to control padding of the text editor, placeholder text, and blockquote drawing.

---

## [0.6.0-alpha02] - 2026-07-06

### 🛠️ Fixed
* **Blockquote Editing Behavior:** Added auto-detection/span creation for blockquote formatting on paste, fixed offset mapping issues with blockquote prefixes, and restored proper newline positioning when deleting a blockquote prefix at the start of a line.
* **Blockquote Styling:** Adjusted default left border width to 4.dp and improved layout drawing offset coordinates to align perfectly with the editor.

---

## [0.6.0-alpha01] - 2026-07-05

### 🚀 Added
* **Blockquote Block:** Added support for rendering blockquote blocks with background color, rounded corners, and a customizable left border.

### 🛠️ Fixed
* **Shift + Enter Behaviour:** Allowed insertion of standard newline characters using Shift + Enter key combination to bypass the editor's block auto-formatting / smart enter logic.

---

## [0.5.0-alpha07] - 2026-06-20

### 🛠️ Fixed
* **Text Wrapping:** Fixed text wrapping behavior by converting trailing space characters to non-breaking spaces (`\u00A0`) and restoring them to normal spaces when they are no longer at the line boundary.
* **Popup Positioning:** Fixed out-of-bounds positioning logic for the inline suggestions popup.

---

## [0.5.0-alpha06] - 2026-06-07

### 🛠️ Fixed
* **Nested Inline Styles:** Fixed parsing failure of nested formatting (e.g. `***__nestedformatting__***`) during editor reloads due to strict overlap checks.

---

## [0.5.0-alpha05] - 2026-06-03

### 🛠️ Fixed
* **Link Display Name Editing:** Resolved an issue where editing a link's display text through the modal dialogue interface broke the link styling.

---

## [0.5.0-alpha04] - 2026-05-30

### ✨ Added
* **Raw Clipboard Bypass (`LocalHyphenRawClipboard`):** Exposes the raw, unintercepted system clipboard so custom editor UI (like link context menus) can write clean values directly without being overridden by Markdown serialization of active editor selections. Essential for Android.

### 🛠️ Fixed
* **Mention Entity Integrity:** Mentions are now treated as single, atomic entities during navigation and backspace/deletions, preventing orphaned syntax.
* **Editor Deletion & State Stability:** Fixed edge-case boundary overlaps on inter-span deletions and visual cursor consistency.

---

## [0.5.0-alpha03] - 2026-05-28

### 🛠️ Fixed
* **Clipboard Serialization Regression:** Reverted the clipboard-overriding guard introduced in `alpha02` which caused serialization to silently break for all text copies containing headings or checkboxes, due to a mismatch between the visual buffer text and the raw state text used in the equality check.

---

## [0.5.0-alpha02] - 2026-05-28

### 🛠️ Fixed
* **Autocomplete & Mention Robustness:** Added the optional `trigger` parameter to `completeMention()` to allow passing explicit trigger context, and prevented active trigger resetting on unfocused selection changes to avoid unintended suggestion popup dismissals.
* **Clipboard Selection Overriding:** Fixed an issue where programmatic or platform-specific copy operations (e.g. copying just the URL of a link) were incorrectly intercepted and overridden by the editor's active text selection checks.

---

## [0.5.0-alpha01] - 2026-05-25

### ✨ Added
* **Mentions & Autocomplete:** Added robust trigger-based autocomplete and interactive mention handling support.
* **Built-in Autocomplete UI:** Introduced the Material 3 `TriggerSuggestions` popup helper for managing option rendering and key events automatically.
* **Flexible State Initialization:** Added optional `triggerConfigs` constructor support to `HyphenTextState` and `rememberHyphenTextState()` to parse mention formatting inside initial texts seamlessly.

---

## [0.4.0-alpha01] - 2026-03-30

### ✨ Added
* **Links Support:** Integrated link formatting with full support for custom dropdowns and link-editing dialogs.
* **Shortcut:** Added `Ctrl/Cmd + K` shortcut to toggle links.
* **New Checkbox UI:** Modernized checkbox design with improved visual alignment and interactive feedback.

### 🛠️ Fixed
* **Text Consistency:** Eliminated manual Zero Width Space (ZWSP) insertion, resolving state synchronization issues and redundant characters that caused cursor "ghosting" behavior.

---

## [0.3.0-alpha01] - 2026-03-18

### ✨ Added
* **Task Lists:** Added support for Markdown checkboxes (`- [ ]` and `- [x]`).
* **List Item Styling:** Introduced `ListItemStyle` to independently style list markers (bullets, numbers, checkboxes) and their content.
* **Shortcut:** Added `Ctrl/Cmd + Enter` shortcut to toggle checkbox states.

### 🛠️ Fixed
* **Style Boundaries & Cursor Sync:** Fixed span destruction on partial character deletion.
* **Continuous Typing:** Enabled continuous typing inside empty tags.

---

## [0.2.0-alpha01] - 2026-03-14

### ✨ Added
* **Markdown Headings:** Support for H1–H6 block-level formatting.

### 🛠️ Fixed
* **Clipboard Cut:** Resolved cross-platform race conditions to ensure the "Cut" action captures Markdown instead of plain text.
* **Span Alignment:** Fixed logic errors in `MarkdownProcessor` that occurred when processing multiple nested styles within the same text range.

---

## [0.1.0-alpha01] - 2026-03-08

### ✨ Added
* **Initial Release:** Core architecture for rich text Markdown editing in Compose.
* **Inline & Block Styles:** Support for Bold, Italic, Lists, and Blockquotes.
* **Clipboard Interception:** Custom clipboard handling to serialize styled text to Markdown.
* **Hardware Shortcuts:** Integrated keybindings for common formatting tasks.
* **Undo/Redo:** Full history management for text and formatting changes.