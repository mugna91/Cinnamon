package com.sosauce.cinnamon.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sosauce.cinnamon.features.phone.data.repository.HiddenCallEntry
import com.sosauce.cinnamon.features.phone.data.repository.HiddenCallsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The numbers and contacts hidden from the call log, in the privacy settings
 */
class HiddenCallsViewModel(
    private val hiddenCallsRepository: HiddenCallsRepository
) : ViewModel() {

    val entries = hiddenCallsRepository.entries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun hideContact(contactUri: Uri) {
        viewModelScope.launch { hiddenCallsRepository.hideContact(contactUri) }
    }

    fun hideNumber(number: String) {
        viewModelScope.launch { hiddenCallsRepository.hideNumber(number) }
    }

    fun show(entry: HiddenCallEntry) {
        viewModelScope.launch { hiddenCallsRepository.show(entry) }
    }
}
