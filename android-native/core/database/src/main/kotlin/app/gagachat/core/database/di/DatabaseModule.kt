package app.gagachat.core.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import app.gagachat.core.database.GagaDatabase
import app.gagachat.core.database.dao.ChatPinnedMessageDao
import app.gagachat.core.database.dao.BlockDao
import app.gagachat.core.database.dao.CallDao
import app.gagachat.core.database.dao.ContactPhotoOverrideDao
import app.gagachat.core.database.dao.ConversationDao
import app.gagachat.core.database.dao.MessageDao
import app.gagachat.core.database.dao.NearbyMessageAttachmentDao
import app.gagachat.core.database.dao.SavedPlaceDao
import app.gagachat.core.database.dao.SyncStateDao
import app.gagachat.core.database.dao.UploadDao
import app.gagachat.core.database.dao.UserDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): GagaDatabase =
        Room.databaseBuilder(context, GagaDatabase::class.java, GagaDatabase.NAME)
            // WAL keeps reads non-blocking while the outbox writes (PDF §9.1).
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(
                GagaDatabase.MIGRATION_1_2,
                GagaDatabase.MIGRATION_2_3,
                GagaDatabase.MIGRATION_3_4,
                GagaDatabase.MIGRATION_4_5,
                GagaDatabase.MIGRATION_5_6,
                GagaDatabase.MIGRATION_6_7,
                GagaDatabase.MIGRATION_7_8,
                GagaDatabase.MIGRATION_8_9,
                GagaDatabase.MIGRATION_9_10,
                GagaDatabase.MIGRATION_10_11,
                GagaDatabase.MIGRATION_11_12,
                GagaDatabase.MIGRATION_12_13,
                GagaDatabase.MIGRATION_13_14,
                GagaDatabase.MIGRATION_14_15,
            )
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()

    @Provides
    fun provideUserDao(db: GagaDatabase): UserDao = db.userDao()

    @Provides
    fun provideConversationDao(db: GagaDatabase): ConversationDao = db.conversationDao()

    @Provides
    fun provideMessageDao(db: GagaDatabase): MessageDao = db.messageDao()

    @Provides
    fun provideNearbyMessageAttachmentDao(db: GagaDatabase): NearbyMessageAttachmentDao =
        db.nearbyMessageAttachmentDao()

    @Provides
    fun provideChatPinnedMessageDao(db: GagaDatabase): ChatPinnedMessageDao = db.chatPinnedMessageDao()

    @Provides
    fun provideCallDao(db: GagaDatabase): CallDao = db.callDao()

    @Provides
    fun provideUploadDao(db: GagaDatabase): UploadDao = db.uploadDao()

    @Provides
    fun provideBlockDao(db: GagaDatabase): BlockDao = db.blockDao()

    @Provides
    fun provideSavedPlaceDao(db: GagaDatabase): SavedPlaceDao = db.savedPlaceDao()

    @Provides
    fun provideContactPhotoOverrideDao(db: GagaDatabase): ContactPhotoOverrideDao =
        db.contactPhotoOverrideDao()

    @Provides
    fun provideSyncStateDao(db: GagaDatabase): SyncStateDao = db.syncStateDao()
}
