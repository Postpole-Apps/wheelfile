package com.postpole.wheelfile.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.postpole.wheelfile.data.attachments.AttachmentProblem
import com.postpole.wheelfile.data.db.Attachment
import com.postpole.wheelfile.data.db.DocumentType
import com.postpole.wheelfile.data.db.OwnerType
import com.postpole.wheelfile.data.db.VehicleDocument
import com.postpole.wheelfile.ui.document.DocumentDetailScreen
import com.postpole.wheelfile.ui.document.DocumentDetailState
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** A document whose attachment file is gone shows the placeholder, reports once, and Remove reaches the delete path. */
@RunWith(RobolectricTestRunner::class)
class MissingAttachmentUiTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val temp = TemporaryFolder()

    private val doc = VehicleDocument(id = 1, vehicleId = 1, type = DocumentType.INSURANCE, title = "Car insurance")
    private val attachment = Attachment(
        id = 9, ownerType = OwnerType.DOCUMENT, ownerId = 1, fileName = "gone.jpg", mimeType = "image/jpeg", sizeBytes = 10, createdAt = 1,
    )

    private fun show(file: File, problems: MutableList<AttachmentProblem>, removed: MutableList<Attachment>) {
        rule.setContent {
            WheelfileTheme(darkTheme = false) {
                DocumentDetailScreen(
                    state = DocumentDetailState(loaded = true, document = doc, attachments = listOf(attachment)),
                    now = 0L,
                    fileFor = { file },
                    onBack = {},
                    onEdit = {},
                    onDelete = {},
                    onAttachmentProblem = { _, p -> problems += p },
                    onRemoveAttachment = { removed += it },
                )
            }
        }
    }

    @Test fun missingFileShowsThePlaceholderAndRemoveDeletesTheRow() {
        val problems = mutableListOf<AttachmentProblem>()
        val removed = mutableListOf<Attachment>()
        show(File(temp.root, "gone.jpg"), problems, removed)

        rule.waitUntil(5_000) { problems.isNotEmpty() }
        rule.onNodeWithText("File not found").assertExists()
        assertEquals(listOf(AttachmentProblem.MISSING), problems)

        rule.onNodeWithText("Remove").performClick()
        assertEquals(listOf(attachment), removed)
    }

    @Test fun emptyFileShowsThePlaceholderToo() {
        val problems = mutableListOf<AttachmentProblem>()
        show(temp.newFile("empty.jpg"), problems, mutableListOf())

        rule.waitUntil(5_000) { problems.isNotEmpty() }
        rule.onNodeWithText("File not found").assertExists()
        assertEquals(listOf(AttachmentProblem.EMPTY), problems)
    }

}
