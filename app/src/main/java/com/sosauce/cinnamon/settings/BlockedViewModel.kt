package com.sosauce.cinnamon.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sosauce.cinnamon.core.datastore.UserPreferences
import com.sosauce.cinnamon.core.telephony.blocking.BlockRule
import com.sosauce.cinnamon.features.contacts.data.repository.ContactsRepository
import com.sosauce.cinnamon.features.contacts.domain.BlockedEntries
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BlockedViewModel(
    private val contactsRepository: ContactsRepository,
    private val userPreferences: UserPreferences
) : ViewModel() {

    val state: StateFlow<BlockedEntries?> = contactsRepository.fetchLatestBlocked()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val blockRules: StateFlow<List<BlockRule>> = userPreferences.blockedPrefixes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun unblock(values: List<String>) {
        viewModelScope.launch { contactsRepository.unblock(values) }
    }

    fun blockContact(contactUri: Uri) {
        viewModelScope.launch { contactsRepository.blockContact(contactUri) }
    }

    fun blockNumber(number: String) {
        viewModelScope.launch { contactsRepository.blockContact(listOf(number)) }
    }

    fun saveBlockRule(rule: BlockRule) {
        viewModelScope.launch { userPreferences.saveBlockedPrefix(rule) }
    }

    fun removeBlockRule(rule: BlockRule) {
        viewModelScope.launch { userPreferences.removeBlockedPrefix(rule.prefix) }
    }
}
