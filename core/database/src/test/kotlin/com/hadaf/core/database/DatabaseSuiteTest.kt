package com.hadaf.core.database

import com.hadaf.core.database.entity.HadafTypeConverters
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.EvidenceTier
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.OutlierFlag
import com.hadaf.domain.psychometrics.model.RenderingTier
import com.hadaf.domain.psychometrics.model.StimulusSeedDomain
import com.hadaf.domain.psychometrics.model.TransferScope
import kotlin.test.Test
import kotlin.test.assertEquals

class DatabaseSuiteTest {

    @Test
    fun verifyAllRoomTypeConvertersRoundTripLosslessly() {
        val conv = HadafTypeConverters()
        AppLanguage.entries.forEach { assertEquals(it, conv.toAppLanguage(conv.fromAppLanguage(it))) }
        LaboratoryId.entries.forEach { assertEquals(it, conv.toLaboratoryId(conv.fromLaboratoryId(it))) }
        EvidenceTier.entries.forEach { assertEquals(it, conv.toEvidenceTier(conv.fromEvidenceTier(it))) }
        TransferScope.entries.forEach { assertEquals(it, conv.toTransferScope(conv.fromTransferScope(it))) }
        OutlierFlag.entries.forEach { assertEquals(it, conv.toOutlierFlag(conv.fromOutlierFlag(it))) }
        RenderingTier.entries.forEach { assertEquals(it, conv.toRenderingTier(conv.fromRenderingTier(it))) }
        AdaptationUserAction.entries.forEach { assertEquals(it, conv.toAdaptationAction(conv.fromAdaptationAction(it))) }
        StimulusSeedDomain.entries.forEach { assertEquals(it, conv.toSeedDomain(conv.fromSeedDomain(it))) }

        val bilingualTags = listOf("پژوهش‌ها", "نیم‌فاصله", "d' = 2.45")
        assertEquals(bilingualTags, conv.toStringList(conv.fromStringList(bilingualTags)))
        assertEquals(emptyList(), conv.toStringList(conv.fromStringList(emptyList())))
    }
}
