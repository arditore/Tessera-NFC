package app.tessera

import app.tessera.core.common.ApplicationScope
import app.tessera.core.domain.repository.NfcRepository
import app.tessera.core.domain.usecase.PruneHistoryUseCase
import app.tessera.core.domain.usecase.RecordScanUseCase
import app.tessera.core.model.OperationOutcome
import app.tessera.core.model.ScanKind
import app.tessera.core.model.TagEvent
import app.tessera.core.model.TagOperation
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Hands every read and every verified write to the history policy, which decides what (if
 * anything) is kept. Lives as long as the process, so a scan is recorded whichever screen is open.
 */
@Singleton
class ScanHistoryRecorder @Inject constructor(
    private val nfc: NfcRepository,
    private val recordScan: RecordScanUseCase,
    private val prune: PruneHistoryUseCase,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch { prune() }
        scope.launch {
            nfc.events.collect { event ->
                when (event) {
                    is TagEvent.Read -> recordScan(event.snapshot, ScanKind.Read)
                    is TagEvent.OperationFinished -> {
                        val outcome = event.outcome as? OperationOutcome.Success ?: return@collect
                        val snapshot = outcome.snapshot ?: return@collect
                        val kind = when (outcome.operation) {
                            is TagOperation.Write -> ScanKind.Write
                            is TagOperation.CopyPages -> ScanKind.Write
                            TagOperation.Erase -> ScanKind.Erase
                            TagOperation.Format -> ScanKind.Format
                            is TagOperation.Verify -> ScanKind.Read
                        }
                        recordScan(snapshot, kind)
                    }
                    else -> Unit
                }
            }
        }
    }
}
