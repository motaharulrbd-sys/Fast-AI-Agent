package ai.antigem.fastai.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import ai.antigem.fastai.data.repository.AdminConfigRepository
import ai.antigem.fastai.data.repository.AnnouncementItem
import ai.antigem.fastai.data.repository.AnnouncementState
import ai.antigem.fastai.data.repository.FeatureFlags
import ai.antigem.fastai.data.repository.UpdateState
import kotlinx.coroutines.flow.StateFlow

/**
 * Exposes the admin-panel-controlled remote config (announcement banner +
 * feature flags) to the UI. Reads start on creation; until Firestore answers
 * (or if it never does — offline, guest, rules not deployed), the safe
 * defaults apply: no announcement, all features on.
 */
class AdminConfigViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AdminConfigRepository(application.applicationContext)

    val announcement: StateFlow<AnnouncementState> = repository.announcement
    val features: StateFlow<FeatureFlags> = repository.features
    val announcements: StateFlow<List<AnnouncementItem>> = repository.announcements
    val update: StateFlow<UpdateState> = repository.update

    init {
        repository.start()
    }
}
