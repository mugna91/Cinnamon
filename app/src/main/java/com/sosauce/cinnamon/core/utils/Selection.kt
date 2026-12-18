package com.sosauce.cinnamon.core.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import com.sosauce.cinnamon.core.utils.selectedAsState
import com.sosauce.sweetselect.SweetSelectState

/**
 * Like SweetSelect's rememberSweetSelectState, without saving the selected items: they're not
 * Parcelable, so saving them crashed the app as soon as it went to the background mid-selection.
 */
@Composable
fun <T> rememberSelectState(): SweetSelectState<T> =
    remember { SweetSelectState(initialSelectedItems = emptySet(), maxSelectable = Int.MAX_VALUE) }

/**
 * Like SweetSelect's isSelectedAsState, keyed on [item]: the library's keeps checking the item a
 * list row was first composed with, so a row whose item got refreshed (e.g. while searching)
 * stayed unchecked once selected.
 */
@Composable
fun <T> SweetSelectState<T>.selectedAsState(item: T): State<Boolean> =
    remember(this, item) { derivedStateOf { item in selectedItems } }
