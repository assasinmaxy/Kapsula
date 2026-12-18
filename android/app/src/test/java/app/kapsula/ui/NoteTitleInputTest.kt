package app.kapsula.ui

import androidx.compose.ui.text.input.KeyboardCapitalization
import org.junit.Assert.assertEquals
import org.junit.Test

class NoteTitleInputTest {

    @Test
    fun titleKeyboardOptionsUseSentenceCapitalization() {
        assertEquals(
            KeyboardCapitalization.Sentences,
            NoteTitleDefaults.TitleKeyboardOptions.capitalization
        )
    }
}
