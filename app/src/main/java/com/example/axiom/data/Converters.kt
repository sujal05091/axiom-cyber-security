package com.example.axiom.data

import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun fromThreatType(value: ThreatType): String {
        return value.name
    }
    
    @TypeConverter
    fun toThreatType(value: String): ThreatType {
        return ThreatType.valueOf(value)
    }
    
    @TypeConverter
    fun fromSeverityLevel(value: SeverityLevel): String {
        return value.name
    }
    
    @TypeConverter
    fun toSeverityLevel(value: String): SeverityLevel {
        return SeverityLevel.valueOf(value)
    }
}
