package de.mm20.launcher2.music

import org.koin.android.ext.koin.androidContext
import de.mm20.launcher2.backup.Backupable
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module

val musicModule = module {
    single<MusicService> { MusicServiceImpl(androidContext(), get(), get()) }
    single { LyricsRepositoryImpl(androidContext()) } bind LyricsRepository::class
    factory<Backupable>(named<LyricsRepository>()) { get<LyricsRepositoryImpl>() }
}