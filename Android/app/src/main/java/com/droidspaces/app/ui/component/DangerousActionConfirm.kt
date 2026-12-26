package com.droidspaces.app.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.util.FocusUtils

/**
 * The "type the confirmation phrase to proceed" gate shared by the dangerous
 * dialogs: an instruction line plus a text field, red from the first letter
 * that does not match the [phrase].
 */
@Composable
fun ConfirmPhraseField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    instruction: String = LocalContext.current.getString(R.string.privileged_confirm_instruction),
    phrase: String = LocalContext.current.getString(R.string.i_understand_caps),
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Characters,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = instruction,
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(phrase) },
            singleLine = true,
            isError = !phrase.startsWith(value),
            shape = MaterialTheme.shapes.large,
            keyboardOptions = KeyboardOptions(capitalization = capitalization, autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = FocusUtils.clearFocusKeyboardActions()
        )
    }
}
