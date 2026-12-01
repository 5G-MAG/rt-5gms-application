package com.fivegmag.a5gmsdawareapplication

import com.fivegmag.a5gmscommonlibrary.models.QosMonitoringReport
import org.junit.Assert.assertEquals
import org.junit.Test

class QosMonitoringReportJsonTest {
    @Test
    fun allPropertiesAreWrittenWithTheNamesOfTs29122InOrder() {
        val report = QosMonitoringReport(
            ulDelays = arrayListOf(10, 12), dlDelays = arrayListOf(8), rtDelays = arrayListOf(18, 20, 22), pdmf = true,
            ulDataRate = "5 Mbps", dlDataRate = "20 Mbps", ulAggrDataRate = "7 Mbps", dlAggrDataRate = "25 Mbps", ulConInfo = 1, dlConInfo = 2
        )
        assertEquals(
            """{"ulDelays":[10,12],"dlDelays":[8],"rtDelays":[18,20,22],"pdmf":true,"ulDataRate":"5 Mbps","dlDataRate":"20 Mbps",""" +
                """"ulAggrDataRate":"7 Mbps","dlAggrDataRate":"25 Mbps","ulConInfo":1,"dlConInfo":2}""",
            QosMonitoringReportJson.toJson(report)
        )
    }

    @Test
    fun onlyThePropertiesThatArePresentAreWritten() {
        assertEquals(
            """{"dlDelays":[8],"pdmf":false,"dlConInfo":2}""",
            QosMonitoringReportJson.toJson(QosMonitoringReport(dlDelays = arrayListOf(8), pdmf = false, dlConInfo = 2))
        )
    }

    @Test
    fun aReportWithoutPropertiesIsAnEmptyObject() {
        assertEquals("{}", QosMonitoringReportJson.toJson(QosMonitoringReport()))
    }

    @Test
    fun theOutputIsOneLine() {
        val json = QosMonitoringReportJson.toJson(QosMonitoringReport(ulDelays = arrayListOf(1, 2), ulDataRate = "1 Mbps"))
        assertEquals(false, json.contains('\n'))
    }
}
