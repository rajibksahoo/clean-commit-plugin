package com.cleancommit.ui.toolwindow

import com.cleancommit.model.CleanCommitConfig
import com.cleancommit.model.CommitInfo
import com.cleancommit.services.CleanCommitStateManager
import com.cleancommit.services.CleanCommitWorkflowService
import com.cleancommit.settings.CleanCommitSettings
import com.cleancommit.ui.dialogs.ForcePushConfirmDialog
import com.cleancommit.ui.preview.CommandPreviewPanel
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.util.ui.JBUI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.Insets
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JCheckBox
import javax.swing.JMenuItem
import javax.swing.JPanel
import javax.swing.JPopupMenu
import javax.swing.JSeparator
import javax.swing.SwingConstants
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

/**
 * Main tool window panel for Clean Commit.
 * Replicates the layout from clean-commit-plugin.html using Swing.
 */
class CleanCommitPanel(
    private val project: Project,
) : JPanel(BorderLayout()), Disposable {

    private val stateManager = project.service<CleanCommitStateManager>()
    private val workflowService = project.service<CleanCommitWorkflowService>()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    // Colors matching the HTML mockup
    private val bg0 = JBColor(Color(13, 15, 17), Color(13, 15, 17))
    private val bg1 = JBColor(Color(19, 22, 24), Color(19, 22, 24))
    private val bg2 = JBColor(Color(26, 29, 33), Color(26, 29, 33))
    private val borderColor = JBColor(Color(42, 47, 53), Color(42, 47, 53))
    private val borderSoft = JBColor(Color(31, 35, 40), Color(31, 35, 40))
    private val textPrimary = JBColor(Color(226, 230, 234), Color(226, 230, 234))
    private val textSecondary = JBColor(Color(122, 131, 144), Color(122, 131, 144))
    private val textMuted = JBColor(Color(74, 82, 96), Color(74, 82, 96))
    private val accent = JBColor(Color(0, 212, 160), Color(0, 212, 160))
    private val warnColor = JBColor(Color(245, 166, 35), Color(245, 166, 35))
    private val infoColor = JBColor(Color(91, 156, 245), Color(91, 156, 245))

    // Hygiene bar components
    private val branchNameLabel = JBLabel()
    private val behindLabel = JBLabel()
    private val modifiedLabel = JBLabel()
    private val untrackedLabel = JBLabel()

    // Target branch
    private val targetButtonsPanel = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0))
    private val otherBranchButton = JButton("other ▾")
    private val otherBranchPopup = JPopupMenu()
    private var targetButtons = mutableMapOf<String, JButton>()

    // Options
    private val squashCheckbox = JCheckBox("Squash commits")
    private val squashCountLabel = JBLabel()
    private val uncommittedCheckbox = JCheckBox("Include uncommitted")
    private val unstagedCheckbox = JCheckBox("Include unstaged")

    // Commit list
    private val commitListPanel = JPanel()
    private val commitListHeader = JPanel(BorderLayout())
    private val commitEntriesPanel = JPanel()
    private var commitListExpanded = false
    private var squashMsgAutoPopulated = false

    // Squash commit message
    private val squashMsgSection = JPanel(BorderLayout(0, 4))
    private val squashMsgArea = JBTextArea(1, 40)
    private val squashCharCountLabel = JBLabel("0 / 72")

    // Uncommitted commit message
    private val commitMsgSection = JPanel(BorderLayout(0, 4))
    private val commitMsgArea = JBTextArea(1, 40)
    private val charCountLabel = JBLabel("0 / 72")

    // Preview
    private val commandPreview = CommandPreviewPanel()

    // Actions
    private val resetButton = JButton("reset")
    private val cleanButton = JButton("clean")
    private val cleanPushButton = JButton("clean & push")

    // Squash warning
    private val squashWarnLabel = JBLabel("⚠ Squash rewrites history — use only on private branches")

    // Error display
    private val errorLabel = JBLabel()

    init {
        background = bg1
        buildLayout()
        bindActions()
        subscribeToState()
    }

    private fun buildLayout() {
        // ── Hygiene Bar (top) ──
        val hygieneBar = JPanel(FlowLayout(FlowLayout.LEFT, 10, 0))
        hygieneBar.background = bg0
        hygieneBar.border = BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, borderSoft),
            JBUI.Borders.empty(6, 10)
        )

        branchNameLabel.foreground = textPrimary
        branchNameLabel.font = monoFont(11f)

        val branchIcon = JBLabel("⎇")
        branchIcon.foreground = accent
        branchIcon.font = monoFont(11f)

        val sep = JSeparator(SwingConstants.VERTICAL)
        sep.preferredSize = Dimension(1, 14)

        behindLabel.foreground = textSecondary
        behindLabel.font = monoFont(9f)
        modifiedLabel.foreground = textSecondary
        modifiedLabel.font = monoFont(9f)
        untrackedLabel.foreground = textMuted
        untrackedLabel.font = monoFont(9f)

        hygieneBar.add(branchIcon)
        hygieneBar.add(branchNameLabel)
        hygieneBar.add(sep)
        hygieneBar.add(createDot(warnColor))
        hygieneBar.add(behindLabel)
        hygieneBar.add(createDot(infoColor))
        hygieneBar.add(modifiedLabel)
        hygieneBar.add(createDot(textMuted))
        hygieneBar.add(untrackedLabel)

        add(hygieneBar, BorderLayout.NORTH)

        // ── Main body (scrollable) ──
        val body = JPanel()
        body.layout = BoxLayout(body, BoxLayout.Y_AXIS)
        body.background = bg1
        body.border = JBUI.Borders.empty(12, 14)

        // Rebase target section
        body.add(createLabel("REBASE ONTO"))
        body.add(Box.createVerticalStrut(4))
        body.add(createTargetSection())
        body.add(Box.createVerticalStrut(10))
        body.add(createDivider())
        body.add(Box.createVerticalStrut(10))

        // Options section
        body.add(createLabel("OPTIONS"))
        body.add(Box.createVerticalStrut(4))
        body.add(createOptionsSection())
        body.add(Box.createVerticalStrut(4))

        // Commit list
        body.add(createCommitListSection())
        body.add(Box.createVerticalStrut(4))

        // Squash warning
        squashWarnLabel.foreground = warnColor
        squashWarnLabel.font = monoFont(9f)
        squashWarnLabel.border = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(JBColor(Color(245, 166, 35, 51), Color(245, 166, 35, 51))),
            JBUI.Borders.empty(4, 8)
        )
        squashWarnLabel.isOpaque = true
        squashWarnLabel.background = JBColor(Color(245, 166, 35, 25), Color(245, 166, 35, 25))
        val warnWrapper = wrapFullWidth(squashWarnLabel)
        body.add(warnWrapper)
        body.add(Box.createVerticalStrut(10))

        // Squash commit message section (visible when squash is ON)
        body.add(createSquashMessageSection())
        body.add(Box.createVerticalStrut(8))

        // Uncommitted commit message section (visible when include uncommitted is ON)
        body.add(createCommitMessageSection())
        body.add(Box.createVerticalStrut(10))
        body.add(createDivider())
        body.add(Box.createVerticalStrut(10))

        // Error display
        errorLabel.foreground = JBColor(Color(224, 82, 82), Color(224, 82, 82))
        errorLabel.font = monoFont(9.5f)
        errorLabel.isVisible = false
        body.add(wrapFullWidth(errorLabel))

        // Command preview
        body.add(createLabel("PREVIEW"))
        body.add(Box.createVerticalStrut(4))
        body.add(wrapFullWidth(commandPreview))
        body.add(Box.createVerticalStrut(12))

        // Action bar
        body.add(createActionBar())

        val scrollPane = JBScrollPane(body)
        scrollPane.border = null
        scrollPane.verticalScrollBar.unitIncrement = 16
        add(scrollPane, BorderLayout.CENTER)
    }

    private fun createTargetSection(): JPanel {
        val panel = JPanel(BorderLayout(6, 0))
        panel.isOpaque = false
        panel.maximumSize = Dimension(Int.MAX_VALUE, 36)

        targetButtonsPanel.isOpaque = false
        panel.add(targetButtonsPanel, BorderLayout.CENTER)

        // "Other" dropdown button
        styleButton(otherBranchButton, isSmall = true)
        otherBranchButton.addActionListener {
            otherBranchPopup.show(otherBranchButton, 0, otherBranchButton.height)
        }
        panel.add(otherBranchButton, BorderLayout.EAST)

        return panel
    }

    private fun createOptionsSection(): JPanel {
        val panel = JPanel()
        panel.layout = BoxLayout(panel, BoxLayout.Y_AXIS)
        panel.isOpaque = false

        // Squash
        val squashRow = JPanel(BorderLayout(8, 0))
        squashRow.isOpaque = false
        squashRow.maximumSize = Dimension(Int.MAX_VALUE, 28)
        styleCheckbox(squashCheckbox)
        squashCountLabel.foreground = textMuted
        squashCountLabel.font = monoFont(9f)
        squashRow.add(squashCheckbox, BorderLayout.WEST)
        squashRow.add(squashCountLabel, BorderLayout.CENTER)
        panel.add(squashRow)
        panel.add(Box.createVerticalStrut(2))

        // Uncommitted
        val uncommittedRow = wrapFullWidth(uncommittedCheckbox)
        uncommittedRow.maximumSize = Dimension(Int.MAX_VALUE, 28)
        styleCheckbox(uncommittedCheckbox)
        panel.add(uncommittedRow)
        panel.add(Box.createVerticalStrut(2))

        // Unstaged
        val unstagedRow = wrapFullWidth(unstagedCheckbox)
        unstagedRow.maximumSize = Dimension(Int.MAX_VALUE, 28)
        styleCheckbox(unstagedCheckbox)
        panel.add(unstagedRow)

        return panel
    }

    private fun createCommitListSection(): JPanel {
        commitListPanel.layout = BoxLayout(commitListPanel, BoxLayout.Y_AXIS)
        commitListPanel.isOpaque = false

        // Header
        commitListHeader.isOpaque = false
        commitListHeader.cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        commitListHeader.border = JBUI.Borders.empty(4, 8)

        val headerLabel = JBLabel("▸ COMMITS TO SQUASH")
        headerLabel.foreground = textMuted
        headerLabel.font = monoFont(9f)

        val squashIntoLabel = JBLabel("→ single commit")
        squashIntoLabel.foreground = accent
        squashIntoLabel.font = monoFont(8.5f)

        commitListHeader.add(headerLabel, BorderLayout.WEST)
        commitListHeader.add(squashIntoLabel, BorderLayout.EAST)

        commitListHeader.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                commitListExpanded = !commitListExpanded
                headerLabel.text = if (commitListExpanded) "▾ COMMITS TO SQUASH" else "▸ COMMITS TO SQUASH"
                commitEntriesPanel.isVisible = commitListExpanded
                commitListPanel.revalidate()
            }
        })

        // Entries
        commitEntriesPanel.layout = BoxLayout(commitEntriesPanel, BoxLayout.Y_AXIS)
        commitEntriesPanel.isOpaque = false
        commitEntriesPanel.isVisible = false
        commitEntriesPanel.border = BorderFactory.createMatteBorder(1, 0, 0, 0, borderSoft)

        commitListPanel.add(commitListHeader)
        commitListPanel.add(commitEntriesPanel)

        val wrapper = JPanel(BorderLayout())
        wrapper.isOpaque = true
        wrapper.background = bg0
        wrapper.border = BorderFactory.createLineBorder(borderSoft)
        wrapper.add(commitListPanel, BorderLayout.CENTER)
        wrapper.maximumSize = Dimension(Int.MAX_VALUE, 300)

        return wrapper
    }

    private fun createSquashMessageSection(): JPanel {
        squashMsgSection.isOpaque = false
        squashMsgSection.border = JBUI.Borders.empty(0)

        squashMsgSection.add(createLabel("SQUASH COMMIT MESSAGE"), BorderLayout.NORTH)

        squashMsgArea.font = monoFont(11f)
        squashMsgArea.foreground = textPrimary
        squashMsgArea.background = bg2
        squashMsgArea.caretColor = accent
        squashMsgArea.lineWrap = true
        squashMsgArea.wrapStyleWord = true
        squashMsgArea.border = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(borderColor),
            JBUI.Borders.empty(6, 8)
        )
        squashMsgSection.add(squashMsgArea, BorderLayout.CENTER)

        val hintPanel = JPanel(BorderLayout())
        hintPanel.isOpaque = false
        hintPanel.border = JBUI.Borders.emptyTop(2)

        val hintLabel = JBLabel("auto-populated from latest commit")
        hintLabel.foreground = textMuted
        hintLabel.font = monoFont(9f)

        squashCharCountLabel.foreground = textMuted
        squashCharCountLabel.font = monoFont(9f)

        hintPanel.add(hintLabel, BorderLayout.WEST)
        hintPanel.add(squashCharCountLabel, BorderLayout.EAST)

        squashMsgSection.add(hintPanel, BorderLayout.SOUTH)

        return squashMsgSection
    }

    private fun createCommitMessageSection(): JPanel {
        commitMsgSection.isOpaque = false
        commitMsgSection.border = JBUI.Borders.empty(0)

        commitMsgSection.add(createLabel("UNCOMMITTED CHANGES MESSAGE"), BorderLayout.NORTH)

        commitMsgArea.font = monoFont(11f)
        commitMsgArea.foreground = textPrimary
        commitMsgArea.background = bg2
        commitMsgArea.caretColor = accent
        commitMsgArea.lineWrap = true
        commitMsgArea.wrapStyleWord = true
        commitMsgArea.border = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(borderColor),
            JBUI.Borders.empty(6, 8)
        )
        commitMsgSection.add(commitMsgArea, BorderLayout.CENTER)

        val hintPanel = JPanel(BorderLayout())
        hintPanel.isOpaque = false
        hintPanel.border = JBUI.Borders.emptyTop(2)

        val hintLabel = JBLabel("conventional commit recommended")
        hintLabel.foreground = textMuted
        hintLabel.font = monoFont(9f)

        charCountLabel.foreground = textMuted
        charCountLabel.font = monoFont(9f)

        hintPanel.add(hintLabel, BorderLayout.WEST)
        hintPanel.add(charCountLabel, BorderLayout.EAST)

        commitMsgSection.add(hintPanel, BorderLayout.SOUTH)

        return commitMsgSection
    }

    private fun createActionBar(): JPanel {
        val panel = JPanel(BorderLayout(8, 0))
        panel.isOpaque = false
        panel.maximumSize = Dimension(Int.MAX_VALUE, 36)

        styleButton(resetButton, isSmall = true)
        panel.add(resetButton, BorderLayout.WEST)

        // Two action buttons: Clean (rebase+squash) and Push
        val buttonsPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 6, 0))
        buttonsPanel.isOpaque = false

        cleanButton.background = accent
        cleanButton.foreground = Color(10, 13, 16)
        cleanButton.font = monoFont(11f, Font.BOLD)
        cleanButton.isFocusPainted = false
        cleanButton.border = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(accent),
            JBUI.Borders.empty(6, 16)
        )
        cleanButton.cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        buttonsPanel.add(cleanButton)

        cleanPushButton.background = bg2
        cleanPushButton.foreground = accent
        cleanPushButton.font = monoFont(11f, Font.BOLD)
        cleanPushButton.isFocusPainted = false
        cleanPushButton.border = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(accent),
            JBUI.Borders.empty(6, 16)
        )
        cleanPushButton.cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        buttonsPanel.add(cleanPushButton)

        panel.add(buttonsPanel, BorderLayout.CENTER)

        return panel
    }

    private fun bindActions() {
        squashCheckbox.addActionListener {
            stateManager.toggleSquash(squashCheckbox.isSelected)
        }
        uncommittedCheckbox.addActionListener {
            stateManager.toggleIncludeUncommitted(uncommittedCheckbox.isSelected)
        }
        unstagedCheckbox.addActionListener {
            stateManager.toggleIncludeUnstaged(unstagedCheckbox.isSelected)
        }

        squashMsgArea.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) = onSquashMsgChanged()
            override fun removeUpdate(e: DocumentEvent) = onSquashMsgChanged()
            override fun changedUpdate(e: DocumentEvent) = onSquashMsgChanged()
        })

        commitMsgArea.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) = onCommitMsgChanged()
            override fun removeUpdate(e: DocumentEvent) = onCommitMsgChanged()
            override fun changedUpdate(e: DocumentEvent) = onCommitMsgChanged()
        })

        resetButton.addActionListener {
            stateManager.resetToDefaults()
            squashMsgAutoPopulated = false
            squashMsgArea.text = ""
            commitMsgArea.text = ""
        }

        cleanButton.addActionListener { onCleanClicked() }
        cleanPushButton.addActionListener { onCleanPushClicked() }
    }

    private fun onSquashMsgChanged() {
        val text = squashMsgArea.text
        stateManager.updateSquashMessage(text)
        val len = text.length
        squashCharCountLabel.text = "$len / 72"
        squashCharCountLabel.foreground = if (len > 72) warnColor else textMuted
    }

    private fun onCommitMsgChanged() {
        val text = commitMsgArea.text
        stateManager.updateCommitMessage(text)
        val len = text.length
        charCountLabel.text = "$len / 72"
        charCountLabel.foreground = if (len > 72) warnColor else textMuted
    }

    private fun buildConfig(): CleanCommitConfig {
        val state = stateManager.state.value
        return CleanCommitConfig(
            targetBranch = state.targetBranch,
            squashCommits = state.squashEnabled,
            includeUncommitted = state.includeUncommitted,
            includeUnstaged = state.includeUnstaged,
            commitMessage = state.commitMessage,
            squashMessage = state.squashMessage,
        )
    }

    private fun onCleanClicked() {
        workflowService.executeClean(buildConfig())
    }

    private fun onCleanPushClicked() {
        val state = stateManager.state.value
        val settings = CleanCommitSettings.getInstance(project)

        if (settings.state.confirmBeforeForcePush) {
            val dialog = ForcePushConfirmDialog(
                project,
                state.currentBranch?.name ?: "unknown",
                workflowService.validatePreconditions(buildConfig()),
            )
            if (!dialog.showAndGet()) return
        }

        workflowService.execute(buildConfig())
    }

    private fun subscribeToState() {
        scope.launch {
            stateManager.state.collectLatest { state ->
                ApplicationManager.getApplication().invokeLater {
                    updateUi(state)
                }
            }
        }
    }

    private fun updateUi(state: CleanCommitStateManager.UiState) {
        // Hygiene bar
        branchNameLabel.text = state.currentBranch?.name ?: "no branch"
        behindLabel.text = "${state.changeStats?.commitsBehind ?: 0} behind"
        modifiedLabel.text = "${state.changeStats?.modified ?: 0} modified"
        untrackedLabel.text = "${state.changeStats?.untracked ?: 0} untracked"

        // Target branch buttons
        rebuildTargetButtons(state.quickSelectBranches, state.targetBranch)
        rebuildOtherDropdown(state.otherBranches, state.targetBranch)

        // Options
        squashCheckbox.isSelected = state.squashEnabled
        squashCountLabel.text = "${state.commitsToSquash.size} commits"
        uncommittedCheckbox.isSelected = state.includeUncommitted
        unstagedCheckbox.isSelected = state.includeUnstaged

        // Commit list visibility
        commitListPanel.parent?.isVisible = state.squashEnabled
        squashWarnLabel.parent?.isVisible = state.squashEnabled

        // Commit entries
        rebuildCommitEntries(state.commitsToSquash)

        // Squash message section: visible only when squash is ON
        squashMsgSection.isVisible = state.squashEnabled

        // Uncommitted message section: visible only when include uncommitted is ON
        commitMsgSection.isVisible = state.includeUncommitted

        // Auto-populate squash message from latest commit (only once)
        if (!squashMsgAutoPopulated && squashMsgArea.text.isEmpty() && state.lastCommitMessage.isNotEmpty()) {
            squashMsgAutoPopulated = true
            squashMsgArea.text = state.lastCommitMessage
            stateManager.updateSquashMessage(state.lastCommitMessage)
        }

        // Command preview
        commandPreview.updateSteps(state.planSteps)

        // Error
        if (state.errorMessage != null) {
            errorLabel.text = "⚠ ${state.errorMessage}"
            errorLabel.isVisible = true
        } else {
            errorLabel.isVisible = false
        }

        // Button states
        if (state.isRunning) {
            cleanButton.text = "running..."
            cleanButton.isEnabled = false
            cleanButton.background = bg2
            cleanButton.foreground = accent
            cleanPushButton.isEnabled = false
        } else {
            cleanButton.text = "clean"
            cleanButton.isEnabled = true
            cleanButton.background = accent
            cleanButton.foreground = Color(10, 13, 16)
            cleanPushButton.isEnabled = true
        }

        revalidate()
        repaint()
    }

    private fun rebuildTargetButtons(branches: List<String>, activeBranch: String) {
        targetButtonsPanel.removeAll()
        targetButtons.clear()

        branches.forEach { branch ->
            val btn = JButton(branch)
            styleButton(btn, isSmall = true)
            if (branch == activeBranch) {
                btn.foreground = accent
                btn.border = BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(accent),
                    JBUI.Borders.empty(4, 8)
                )
            }
            btn.addActionListener { stateManager.updateTargetBranch(branch) }
            targetButtons[branch] = btn
            targetButtonsPanel.add(btn)
        }

        targetButtonsPanel.revalidate()
        targetButtonsPanel.repaint()
    }

    private fun rebuildOtherDropdown(branches: List<String>, activeBranch: String) {
        otherBranchPopup.removeAll()

        branches.forEach { branch ->
            val item = JMenuItem("origin/$branch")
            item.font = monoFont(10.5f)
            if (branch == activeBranch) {
                item.foreground = accent
            }
            item.addActionListener { stateManager.updateTargetBranch(branch) }
            otherBranchPopup.add(item)
        }

        // Highlight "other" button if active branch is in the dropdown
        if (activeBranch in branches) {
            otherBranchButton.foreground = accent
            otherBranchButton.border = BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(accent),
                JBUI.Borders.empty(4, 8)
            )
        } else {
            otherBranchButton.foreground = textMuted
            otherBranchButton.border = BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(borderColor),
                JBUI.Borders.empty(4, 8)
            )
        }
    }

    private fun rebuildCommitEntries(commits: List<CommitInfo>) {
        commitEntriesPanel.removeAll()

        commits.forEach { commit ->
            val row = JPanel(GridBagLayout())
            row.isOpaque = false
            row.border = JBUI.Borders.empty(3, 8)
            row.maximumSize = Dimension(Int.MAX_VALUE, 22)

            val gbc = GridBagConstraints()

            // Hash
            gbc.gridx = 0; gbc.weightx = 0.0; gbc.fill = GridBagConstraints.NONE
            gbc.insets = Insets(0, 0, 0, 8)
            val hashLabel = JBLabel(commit.hash)
            hashLabel.foreground = accent
            hashLabel.font = monoFont(9f)
            row.add(hashLabel, gbc)

            // Message
            gbc.gridx = 1; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL
            gbc.insets = Insets(0, 0, 0, 8)
            val msgLabel = JBLabel(commit.message)
            msgLabel.foreground = textSecondary
            msgLabel.font = monoFont(10f)
            row.add(msgLabel, gbc)

            // Time
            gbc.gridx = 2; gbc.weightx = 0.0; gbc.fill = GridBagConstraints.NONE
            gbc.insets = Insets(0, 0, 0, 0)
            val timeLabel = JBLabel(formatRelativeTime(commit.timestamp))
            timeLabel.foreground = textMuted
            timeLabel.font = monoFont(8.5f)
            row.add(timeLabel, gbc)

            commitEntriesPanel.add(row)
        }

        commitEntriesPanel.revalidate()
        commitEntriesPanel.repaint()
    }

    // ── Helpers ──

    private fun createLabel(text: String): JBLabel {
        val label = JBLabel(text)
        label.foreground = textMuted
        label.font = monoFont(9f)
        label.border = JBUI.Borders.emptyBottom(2)
        return label
    }

    private fun createDivider(): JSeparator {
        val sep = JSeparator()
        sep.foreground = borderSoft
        sep.maximumSize = Dimension(Int.MAX_VALUE, 1)
        return sep
    }

    private fun createDot(color: Color): JPanel {
        val dot = JPanel()
        dot.background = color
        dot.preferredSize = Dimension(5, 5)
        dot.maximumSize = Dimension(5, 5)
        dot.isOpaque = true
        return dot
    }

    private fun wrapFullWidth(component: javax.swing.JComponent): JPanel {
        val panel = JPanel(BorderLayout())
        panel.isOpaque = false
        panel.add(component, BorderLayout.CENTER)
        return panel
    }

    private fun styleButton(button: JButton, isSmall: Boolean = false) {
        button.background = bg2
        button.foreground = textSecondary
        button.font = monoFont(if (isSmall) 10f else 11f)
        button.isFocusPainted = false
        button.border = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(borderColor),
            JBUI.Borders.empty(4, 8)
        )
        button.cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
    }

    private fun styleCheckbox(cb: JCheckBox) {
        cb.foreground = textPrimary
        cb.font = monoFont(11f)
        cb.isOpaque = false
    }

    private fun monoFont(size: Float, style: Int = Font.PLAIN): Font {
        return Font("JetBrains Mono", style, size.toInt())
    }

    private fun formatRelativeTime(epochMs: Long): String {
        val diff = System.currentTimeMillis() - epochMs
        val minutes = diff / 60_000
        val hours = minutes / 60
        val days = hours / 24
        return when {
            days > 0 -> "${days}d"
            hours > 0 -> "${hours}h"
            minutes > 0 -> "${minutes}m"
            else -> "now"
        }
    }

    override fun dispose() {
        scope.cancel()
    }
}
