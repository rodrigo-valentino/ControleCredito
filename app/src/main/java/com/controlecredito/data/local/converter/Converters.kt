package com.controlecredito.data.local.converter

import androidx.room.TypeConverter
import com.controlecredito.domain.model.InterestChargeModel
import com.controlecredito.domain.model.InterestFrequency
import com.controlecredito.domain.model.InterestType

/** Conversores explícitos: gravam o nome do enum, imune a mudanças de ordem. */
class Converters {
    @TypeConverter fun fromInterestType(v: InterestType): String = v.name
    @TypeConverter fun toInterestType(v: String): InterestType = InterestType.valueOf(v)

    @TypeConverter fun fromFrequency(v: InterestFrequency): String = v.name
    @TypeConverter fun toFrequency(v: String): InterestFrequency = InterestFrequency.valueOf(v)

    @TypeConverter fun fromChargeModel(v: InterestChargeModel): String = v.name
    @TypeConverter fun toChargeModel(v: String): InterestChargeModel = InterestChargeModel.valueOf(v)
}
