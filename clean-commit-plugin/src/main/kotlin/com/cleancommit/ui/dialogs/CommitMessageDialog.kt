package com.cleancommit.ui.dialogs

import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.builder.rows
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

/**
 * Commit message dialog with a text area and character count.
 */
class CommitMessageDialog(
    project: Project,
    private val initialMessage: String = "",
) : DialogWrapper(project) {

    private val textArea = JBTextArea(initialMessage, 3, 60)
    private val charCountLabel = JLabel("${initialMessage.length} / 72")

    var commitMessage: String = initialMessage
        private set

    init {
        title = "Commit Message"
        setOKButtonText("OK")
        init()
    }

    override fun createCenterPanel(): JComponent {
        val mainPanel = JPanel(BorderLayout(0, 8))
        mainPanel.border = JBUI.Borders.empty(4)

        textArea.lineWrap = true
        textArea.wrapStyleWord = true
        textArea.font = JBUI.Fonts.label(13f)

        textArea.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) = updateCount()
            override fun removeUpdate(e: DocumentEvent) = updateCount()
            override fun changedUpdate(e: DocumentEvent) = updateCount()
        })

        mainPanel.add(textArea, BorderLayout.CENTER)

        val hintPanel = JPanel(BorderLayout())
        hintPanel.add(JLabel("Conventional commit format recommended"), BorderLayout.WEST)
        hintPanel.add(charCountLabel, BorderLayout.EAST)
        mainPanel.add(hintPanel, BorderLayout.SOUTH)

        return mainPanel
    }

    private fun updateCount() {
        val len = textArea.text.length
        charCountLabel.text = "$len / 72"
        commitMessage = textArea.text
    }

    override fun doOKAction() {
        commitMessage = textArea.text
        super.doOKAction()
    }
}
