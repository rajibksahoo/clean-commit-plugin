package com.cleancommit.ui.preview

import com.cleancommit.model.CommitPlanStep
import com.cleancommit.model.StepStatus
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Color
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import javax.swing.BorderFactory
import javax.swing.JPanel

/**
 * Renders the command preview section matching the HTML mockup.
 * Shows git commands with syntax highlighting and step status indicators.
 */
class CommandPreviewPanel : JPanel(BorderLayout()) {

    private val linesPanel = JPanel(GridBagLayout())

    private val accentColor = JBColor(Color(0, 212, 160), Color(0, 212, 160))
    private val keywordColor = JBColor(Color(122, 131, 144), Color(122, 131, 144))
    private val dimColor = JBColor(Color(74, 82, 96), Color(74, 82, 96))

    init {
        background = JBColor(Color(13, 15, 17), Color(13, 15, 17))
        border = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(JBColor(Color(31, 35, 40), Color(31, 35, 40))),
            BorderFactory.createEmptyBorder(8, 10, 8, 10)
        )

        linesPanel.isOpaque = false
        add(linesPanel, BorderLayout.CENTER)
    }

    fun updateSteps(steps: List<CommitPlanStep>) {
        linesPanel.removeAll()

        val gbc = GridBagConstraints().apply {
            gridx = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            anchor = GridBagConstraints.NORTHWEST
            insets = JBUI.insets(1, 0)
        }

        steps.forEachIndexed { index, step ->
            gbc.gridy = index
            linesPanel.add(createStepLine(step), gbc)
        }

        // Push remaining space to bottom
        gbc.gridy = steps.size
        gbc.weighty = 1.0
        linesPanel.add(JPanel().apply { isOpaque = false }, gbc)

        revalidate()
        repaint()
    }

    private fun createStepLine(step: CommitPlanStep): JPanel {
        val linePanel = JPanel(BorderLayout(6, 0))
        linePanel.isOpaque = false

        // Status indicator
        val statusIcon = when (step.status) {
            StepStatus.PENDING -> "○"
            StepStatus.RUNNING -> "⏳"
            StepStatus.COMPLETED -> "✓"
            StepStatus.FAILED -> "✗"
            StepStatus.SKIPPED -> "–"
        }
        val statusColor = when (step.status) {
            StepStatus.PENDING -> dimColor
            StepStatus.RUNNING -> accentColor
            StepStatus.COMPLETED -> accentColor
            StepStatus.FAILED -> JBColor(Color(224, 82, 82), Color(224, 82, 82))
            StepStatus.SKIPPED -> dimColor
        }

        val statusLabel = JBLabel(statusIcon)
        statusLabel.foreground = statusColor
        statusLabel.font = JBUI.Fonts.smallFont()
        linePanel.add(statusLabel, BorderLayout.WEST)

        // Command text with syntax highlighting
        val commandLabel = JBLabel(highlightCommand(step.gitCommand))
        commandLabel.font = JBUI.Fonts.smallFont()
        linePanel.add(commandLabel, BorderLayout.CENTER)

        return linePanel
    }

    private fun highlightCommand(cmd: String): String {
        val parts = cmd.split(" ", limit = 2)
        if (parts.size < 2) return "<html><font color='${colorHex(keywordColor)}'>$cmd</font></html>"

        val keyword = parts[0] // "git"
        val rest = parts[1]

        // Highlight flags (--xxx, -x) in accent color
        val highlighted = rest.replace(Regex("(--?[a-zA-Z-]+)")) { match ->
            "<font color='${colorHex(accentColor)}'>${match.value}</font>"
        }

        return "<html><font color='${colorHex(keywordColor)}'>$keyword</font> " +
            "<font color='${colorHex(dimColor)}'>$highlighted</font></html>"
    }

    private fun colorHex(color: Color): String {
        return String.format("#%02x%02x%02x", color.red, color.green, color.blue)
    }
}
