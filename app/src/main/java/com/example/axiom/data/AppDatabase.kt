package com.example.axiom.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        ThreatLog::class,
        SensitiveApp::class,
        AntiTheftSettings::class,
        VoiceCommand::class,
        SecuritySettings::class
    ],
    version = 3,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun threatLogDao(): ThreatLogDao
    abstract fun sensitiveAppDao(): SensitiveAppDao
    abstract fun antiTheftSettingsDao(): AntiTheftSettingsDao
    abstract fun voiceCommandDao(): VoiceCommandDao
    abstract fun securitySettingsDao(): SecuritySettingsDao
    
    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null
        
        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "axiom_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
