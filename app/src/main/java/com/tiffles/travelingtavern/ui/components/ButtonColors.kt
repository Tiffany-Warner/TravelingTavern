package com.tiffles.travelingtavern.ui.components

import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/** For every outlined button: its label in the text's color. Material's own is the secondary gray, which looks turned off. */
@Composable
fun outlinedButtonColors(): ButtonColors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
