package com.tiffles.travelingtavern.di

import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.tiffles.travelingtavern.data.media.BackgroundPictures
import com.tiffles.travelingtavern.data.media.CoilSmallPictures
import com.tiffles.travelingtavern.data.media.JpegBackgroundPictures
import com.tiffles.travelingtavern.data.media.SmallPictures
import com.tiffles.travelingtavern.data.repository.ChatBackgroundRepositoryImpl
import com.tiffles.travelingtavern.data.repository.ChatDisplayRepositoryImpl
import com.tiffles.travelingtavern.data.repository.PortraitRepositoryImpl
import com.tiffles.travelingtavern.data.repository.VisualNovelRepositoryImpl
import com.tiffles.travelingtavern.data.session.LeaseFileReader
import com.tiffles.travelingtavern.data.session.ReleaseUploader
import com.tiffles.travelingtavern.data.service.ReplyServiceController
import com.tiffles.travelingtavern.data.media.CoilLoadedPictures
import com.tiffles.travelingtavern.data.media.ContentPictureEncoder
import com.tiffles.travelingtavern.data.media.LoadedPictures
import com.tiffles.travelingtavern.data.media.PictureEncoder
import com.tiffles.travelingtavern.data.remote.AndroidLocalNetworkAccess
import com.tiffles.travelingtavern.data.remote.BasicAuthInterceptor
import com.tiffles.travelingtavern.data.remote.OkHttpConnectionTester
import com.tiffles.travelingtavern.data.remote.OkHttpLeaseFileReader
import com.tiffles.travelingtavern.data.remote.OkHttpReleaseUploader
import com.tiffles.travelingtavern.data.remote.OkHttpSampleDownloader
import com.tiffles.travelingtavern.data.remote.WebViewCookieInterceptor
import com.tiffles.travelingtavern.data.repository.ApiConnectionRepositoryImpl
import com.tiffles.travelingtavern.data.repository.AppPromptRepositoryImpl
import com.tiffles.travelingtavern.data.repository.AppearanceRepositoryImpl
import com.tiffles.travelingtavern.data.repository.AndroidCityRepository
import com.tiffles.travelingtavern.data.repository.CharacterDraftRepositoryImpl
import com.tiffles.travelingtavern.data.repository.CharacterRepositoryImpl
import com.tiffles.travelingtavern.data.repository.ChatSessionRepositoryImpl
import com.tiffles.travelingtavern.data.repository.ContinueChatRepositoryImpl
import com.tiffles.travelingtavern.data.repository.ExtensionRepositoryImpl
import com.tiffles.travelingtavern.data.repository.LeaseRepositoryImpl
import com.tiffles.travelingtavern.data.repository.LorebookImportRepositoryImpl
import com.tiffles.travelingtavern.data.repository.LorebookRepositoryImpl
import com.tiffles.travelingtavern.data.repository.PageRepositoryImpl
import com.tiffles.travelingtavern.data.repository.MemoryBooksDisplayRepositoryImpl
import com.tiffles.travelingtavern.data.repository.MemoryBooksRepositoryImpl
import com.tiffles.travelingtavern.data.repository.MemoryBooksSettingsRepositoryImpl
import com.tiffles.travelingtavern.data.repository.RealTimeRepositoryImpl
import com.tiffles.travelingtavern.data.repository.SceneRepositoryImpl
import com.tiffles.travelingtavern.data.repository.SummariesRepositoryImpl
import com.tiffles.travelingtavern.data.repository.PersonaRepositoryImpl
import com.tiffles.travelingtavern.data.repository.PresetImportRepositoryImpl
import com.tiffles.travelingtavern.data.pictures.AndroidPhotoStore
import com.tiffles.travelingtavern.data.pictures.PhotoStore
import com.tiffles.travelingtavern.data.remote.OkHttpPictureDownloader
import com.tiffles.travelingtavern.data.remote.PictureDownloader
import com.tiffles.travelingtavern.data.repository.ChatPictureRepositoryImpl
import com.tiffles.travelingtavern.data.expressions.ImageDecoderMovingPictures
import com.tiffles.travelingtavern.data.expressions.MovingPictures
import com.tiffles.travelingtavern.data.expressions.PickedExpressionRepositoryImpl
import com.tiffles.travelingtavern.data.media.CoilPictureAhead
import com.tiffles.travelingtavern.data.repository.EmotionRepositoryImpl
import com.tiffles.travelingtavern.data.repository.ExpressionRepositoryImpl
import com.tiffles.travelingtavern.data.repository.GalleryRepositoryImpl
import com.tiffles.travelingtavern.data.repository.OwnPictureRepositoryImpl
import com.tiffles.travelingtavern.data.repository.PhonePictureRepositoryImpl
import com.tiffles.travelingtavern.data.repository.PictureRepositoryImpl
import com.tiffles.travelingtavern.data.repository.PresetRepositoryImpl
import com.tiffles.travelingtavern.data.repository.ServerConfigRepositoryImpl
import com.tiffles.travelingtavern.data.repository.TokenCounterImpl
import com.tiffles.travelingtavern.data.repository.UnsavedCharacterRepositoryImpl
import com.tiffles.travelingtavern.data.repository.UnsentTextRepositoryImpl
import com.tiffles.travelingtavern.data.service.AndroidReplyServiceController
import com.tiffles.travelingtavern.data.settings.AndroidAppNightMode
import com.tiffles.travelingtavern.data.settings.AppNightMode
import com.tiffles.travelingtavern.data.settings.FullSillyTavernBannerStore
import com.tiffles.travelingtavern.data.settings.ExtensionPromptFlag
import com.tiffles.travelingtavern.data.settings.ExtensionPromptStore
import com.tiffles.travelingtavern.data.settings.ChatNamesStore
import com.tiffles.travelingtavern.data.settings.HiddenChatsStore
import com.tiffles.travelingtavern.data.settings.PromptBackupStore
import com.tiffles.travelingtavern.data.settings.PromptBackups
import com.tiffles.travelingtavern.data.settings.settingsDataStore
import com.tiffles.travelingtavern.data.media.CardFileReader
import com.tiffles.travelingtavern.data.media.CharxReader
import com.tiffles.travelingtavern.data.media.ContentCardFileReader
import com.tiffles.travelingtavern.data.media.ZipCharxReader
import com.tiffles.travelingtavern.data.repository.CharacterImportRepositoryImpl
import com.tiffles.travelingtavern.data.repository.LastingSavesImpl
import com.tiffles.travelingtavern.data.repository.OwnVoiceNoteRepositoryImpl
import com.tiffles.travelingtavern.data.webview.PageReloader
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.repository.ChatBackgroundRepository
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import com.tiffles.travelingtavern.domain.repository.AppPromptRepository
import com.tiffles.travelingtavern.domain.repository.AppearanceRepository
import com.tiffles.travelingtavern.domain.repository.CharacterDraftRepository
import com.tiffles.travelingtavern.domain.repository.CharacterImportRepository
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatDisplayRepository
import com.tiffles.travelingtavern.domain.repository.PortraitRepository
import com.tiffles.travelingtavern.domain.repository.VisualNovelRepository
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.ConnectionTester
import com.tiffles.travelingtavern.domain.repository.ContinueChatRepository
import com.tiffles.travelingtavern.domain.repository.ExtensionRepository
import com.tiffles.travelingtavern.domain.repository.FullSillyTavernBannerFlag
import com.tiffles.travelingtavern.domain.repository.ChatNamesRepository
import com.tiffles.travelingtavern.domain.repository.HiddenChatsRepository
import com.tiffles.travelingtavern.domain.repository.CityRepository
import com.tiffles.travelingtavern.domain.repository.LeaseRepository
import com.tiffles.travelingtavern.domain.repository.LocalNetworkAccess
import com.tiffles.travelingtavern.domain.repository.LorebookImportRepository
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksDisplayRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.repository.OwnVoiceNoteRepository
import com.tiffles.travelingtavern.domain.repository.RealTimeRepository
import com.tiffles.travelingtavern.domain.repository.SceneRepository
import com.tiffles.travelingtavern.domain.repository.SummariesRepository
import com.tiffles.travelingtavern.domain.repository.PersonaRepository
import com.tiffles.travelingtavern.domain.repository.PresetImportRepository
import com.tiffles.travelingtavern.domain.repository.ChatPictureRepository
import com.tiffles.travelingtavern.domain.repository.EmotionRepository
import com.tiffles.travelingtavern.domain.repository.ExpressionRepository
import com.tiffles.travelingtavern.domain.repository.PictureAheadRepository
import com.tiffles.travelingtavern.domain.repository.PickedExpressionRepository
import com.tiffles.travelingtavern.domain.repository.GalleryRepository
import com.tiffles.travelingtavern.domain.repository.OwnPictureRepository
import com.tiffles.travelingtavern.domain.repository.PhonePictureRepository
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import com.tiffles.travelingtavern.domain.repository.PresetRepository
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import com.tiffles.travelingtavern.domain.repository.TokenCounter
import com.tiffles.travelingtavern.domain.repository.UnsavedCharacterRepository
import com.tiffles.travelingtavern.domain.repository.UnsentTextRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import com.tiffles.travelingtavern.data.repository.VoiceRepositoryImpl
import com.tiffles.travelingtavern.data.voice.AacEncoder
import com.tiffles.travelingtavern.data.voice.AndroidPhoneSpeech
import com.tiffles.travelingtavern.data.voice.AndroidSamplePlayer
import com.tiffles.travelingtavern.data.voice.AndroidSpeechToText
import com.tiffles.travelingtavern.data.voice.AndroidVoiceRecorder
import com.tiffles.travelingtavern.data.voice.AudioEncoder
import com.tiffles.travelingtavern.data.voice.PhoneSpeech
import com.tiffles.travelingtavern.data.voice.SampleDownloader
import com.tiffles.travelingtavern.data.voice.SamplePlayer
import com.tiffles.travelingtavern.data.voice.SpeechToText
import com.tiffles.travelingtavern.data.voice.VoiceRecorder
import com.tiffles.travelingtavern.domain.repository.LastingSaves
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlin.time.AbstractLongTimeSource
import kotlin.time.DurationUnit
import kotlin.time.TimeSource
import java.io.File

/** The OkHttp client for pictures (Coil): the app's client plus the WebView's cookies for the saved server. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ImageClient

/** The app's folder for files it can make again, which Android may clear. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class CacheFolder

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    abstract fun bindServerConfigRepository(impl: ServerConfigRepositoryImpl): ServerConfigRepository

    @Binds
    abstract fun bindConnectionTester(impl: OkHttpConnectionTester): ConnectionTester

    @Binds
    abstract fun bindCharacterRepository(impl: CharacterRepositoryImpl): CharacterRepository

    @Binds
    abstract fun bindLorebookRepository(impl: LorebookRepositoryImpl): LorebookRepository

    @Binds
    abstract fun bindPageRepository(impl: PageRepositoryImpl): PageRepository

    @Binds
    abstract fun bindLastingSaves(impl: LastingSavesImpl): LastingSaves

    @Binds
    abstract fun bindMemoryBooksRepository(impl: MemoryBooksRepositoryImpl): MemoryBooksRepository

    @Binds
    abstract fun bindMemoryBooksDisplayRepository(impl: MemoryBooksDisplayRepositoryImpl): MemoryBooksDisplayRepository

    @Binds
    abstract fun bindSummariesRepository(impl: SummariesRepositoryImpl): SummariesRepository

    @Binds
    abstract fun bindMemoryBooksSettingsRepository(impl: MemoryBooksSettingsRepositoryImpl): MemoryBooksSettingsRepository

    @Binds
    abstract fun bindPersonaRepository(impl: PersonaRepositoryImpl): PersonaRepository

    @Binds
    abstract fun bindUnsavedCharacterRepository(impl: UnsavedCharacterRepositoryImpl): UnsavedCharacterRepository

    @Binds
    abstract fun bindUnsentTextRepository(impl: UnsentTextRepositoryImpl): UnsentTextRepository

    @Binds
    abstract fun bindCharacterDraftRepository(impl: CharacterDraftRepositoryImpl): CharacterDraftRepository

    @Binds
    abstract fun bindCharacterImportRepository(impl: CharacterImportRepositoryImpl): CharacterImportRepository

    @Binds
    abstract fun bindCardFileReader(impl: ContentCardFileReader): CardFileReader

    @Binds
    internal abstract fun bindCharxReader(impl: ZipCharxReader): CharxReader

    @Binds
    abstract fun bindLocalNetworkAccess(impl: AndroidLocalNetworkAccess): LocalNetworkAccess

    @Binds
    abstract fun bindTokenCounter(impl: TokenCounterImpl): TokenCounter

    @Binds
    abstract fun bindApiConnectionRepository(impl: ApiConnectionRepositoryImpl): ApiConnectionRepository

    @Binds
    abstract fun bindPresetRepository(impl: PresetRepositoryImpl): PresetRepository

    @Binds
    abstract fun bindLorebookImportRepository(impl: LorebookImportRepositoryImpl): LorebookImportRepository

    @Binds
    abstract fun bindPresetImportRepository(impl: PresetImportRepositoryImpl): PresetImportRepository

    @Binds
    abstract fun bindPictureEncoder(impl: ContentPictureEncoder): PictureEncoder

    @Binds
    abstract fun bindChatSessionRepository(impl: ChatSessionRepositoryImpl): ChatSessionRepository

    @Binds
    abstract fun bindContinueChatRepository(impl: ContinueChatRepositoryImpl): ContinueChatRepository

    @Binds
    abstract fun bindSceneRepository(impl: SceneRepositoryImpl): SceneRepository

    @Binds
    abstract fun bindAppPromptRepository(impl: AppPromptRepositoryImpl): AppPromptRepository

    @Binds
    abstract fun bindPictureRepository(impl: PictureRepositoryImpl): PictureRepository

    @Binds
    abstract fun bindChatPictureRepository(impl: ChatPictureRepositoryImpl): ChatPictureRepository

    @Binds
    abstract fun bindPhonePictureRepository(impl: PhonePictureRepositoryImpl): PhonePictureRepository

    @Binds
    @Singleton
    abstract fun bindOwnPictureRepository(impl: OwnPictureRepositoryImpl): OwnPictureRepository

    @Binds
    abstract fun bindGalleryRepository(impl: GalleryRepositoryImpl): GalleryRepository

    @Binds
    abstract fun bindExpressionRepository(impl: ExpressionRepositoryImpl): ExpressionRepository

    @Binds
    abstract fun bindEmotionRepository(impl: EmotionRepositoryImpl): EmotionRepository

    @Binds
    abstract fun bindPictureAheadRepository(impl: CoilPictureAhead): PictureAheadRepository

    @Binds
    abstract fun bindPickedExpressionRepository(impl: PickedExpressionRepositoryImpl): PickedExpressionRepository

    @Binds
    abstract fun bindMovingPictures(impl: ImageDecoderMovingPictures): MovingPictures

    @Binds
    abstract fun bindLoadedPictures(impl: CoilLoadedPictures): LoadedPictures

    @Binds
    abstract fun bindPictureDownloader(impl: OkHttpPictureDownloader): PictureDownloader

    @Binds
    abstract fun bindPhotoStore(impl: AndroidPhotoStore): PhotoStore

    @Binds
    abstract fun bindVoiceRepository(impl: VoiceRepositoryImpl): VoiceRepository

    @Binds
    abstract fun bindOwnVoiceNoteRepository(impl: OwnVoiceNoteRepositoryImpl): OwnVoiceNoteRepository

    @Binds
    abstract fun bindVoiceRecorder(impl: AndroidVoiceRecorder): VoiceRecorder

    @Binds
    abstract fun bindSpeechToText(impl: AndroidSpeechToText): SpeechToText

    @Binds
    abstract fun bindPhoneSpeech(impl: AndroidPhoneSpeech): PhoneSpeech

    @Binds
    abstract fun bindAudioEncoder(impl: AacEncoder): AudioEncoder

    @Binds
    abstract fun bindSamplePlayer(impl: AndroidSamplePlayer): SamplePlayer

    @Binds
    abstract fun bindSampleDownloader(impl: OkHttpSampleDownloader): SampleDownloader

    @Binds
    abstract fun bindRealTimeRepository(impl: RealTimeRepositoryImpl): RealTimeRepository

    @Binds
    abstract fun bindCityRepository(impl: AndroidCityRepository): CityRepository

    @Binds
    abstract fun bindHiddenChatsRepository(impl: HiddenChatsStore): HiddenChatsRepository

    @Binds
    abstract fun bindChatNamesRepository(impl: ChatNamesStore): ChatNamesRepository

    @Binds
    abstract fun bindAppearanceRepository(impl: AppearanceRepositoryImpl): AppearanceRepository

    @Binds
    abstract fun bindChatDisplayRepository(impl: ChatDisplayRepositoryImpl): ChatDisplayRepository

    @Binds
    abstract fun bindVisualNovelRepository(impl: VisualNovelRepositoryImpl): VisualNovelRepository

    @Binds
    abstract fun bindPortraitRepository(impl: PortraitRepositoryImpl): PortraitRepository

    @Binds
    abstract fun bindBackgroundPictures(impl: JpegBackgroundPictures): BackgroundPictures

    @Binds
    abstract fun bindChatBackgroundRepository(impl: ChatBackgroundRepositoryImpl): ChatBackgroundRepository

    @Binds
    abstract fun bindSmallPictures(impl: CoilSmallPictures): SmallPictures

    @Binds
    abstract fun bindAppNightMode(impl: AndroidAppNightMode): AppNightMode

    @Binds
    abstract fun bindPromptBackups(impl: PromptBackupStore): PromptBackups

    @Binds
    abstract fun bindLeaseRepository(impl: LeaseRepositoryImpl): LeaseRepository

    @Binds
    abstract fun bindExtensionRepository(impl: ExtensionRepositoryImpl): ExtensionRepository

    @Binds
    abstract fun bindPageReloader(impl: WebViewHolder): PageReloader

    @Binds
    abstract fun bindExtensionPromptFlag(impl: ExtensionPromptStore): ExtensionPromptFlag

    @Binds
    abstract fun bindFullSillyTavernBannerFlag(impl: FullSillyTavernBannerStore): FullSillyTavernBannerFlag

    @Binds
    abstract fun bindLeaseFileReader(impl: OkHttpLeaseFileReader): LeaseFileReader

    @Binds
    abstract fun bindReleaseUploader(impl: OkHttpReleaseUploader): ReleaseUploader

    @Binds
    abstract fun bindReplyServiceController(impl: AndroidReplyServiceController): ReplyServiceController

    companion object {
        @Provides
        @Singleton
        fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
            context.settingsDataStore

        /** Time since the phone started, also while it sleeps: for measuring how long something takes. */
        @Provides
        @Singleton
        fun provideElapsedTime(): TimeSource.WithComparableMarks = object : AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
            override fun read(): Long = SystemClock.elapsedRealtime()
        }

        @Provides
        @CacheFolder
        fun provideCacheFolder(@ApplicationContext context: Context): File = context.cacheDir

        /** The one OkHttp client for the app. Coil and the bridge reuse it so auth applies everywhere. */
        @Provides
        @Singleton
        fun provideOkHttpClient(authInterceptor: BasicAuthInterceptor): OkHttpClient =
            OkHttpClient.Builder()
                .addInterceptor(authInterceptor)
                .build()

        /**
         * Derived from the app's client (login, timeouts and connections shared). The cookie is a
         * network interceptor so it is added per redirect hop, only for the saved server.
         */
        @Provides
        @Singleton
        @ImageClient
        fun provideImageClient(client: OkHttpClient, cookieInterceptor: WebViewCookieInterceptor): OkHttpClient =
            client.newBuilder()
                .addNetworkInterceptor(cookieInterceptor)
                .build()
    }
}
