package app.tessera.core.nfc

import app.tessera.core.domain.repository.NfcRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class NfcModule {
    @Binds
    abstract fun bindNfcRepository(controller: NfcController): NfcRepository
}
