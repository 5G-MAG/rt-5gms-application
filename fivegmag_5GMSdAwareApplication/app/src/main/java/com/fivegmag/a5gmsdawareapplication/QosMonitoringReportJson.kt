package com.fivegmag.a5gmsdawareapplication

import com.fivegmag.a5gmscommonlibrary.models.QosMonitoringReport
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The QosMonitoringReport (TS 29.122 clause 5.4.2.7) as a single-line JSON object for the log and the screen: only the properties that
 * are present, with the property names of the type and in the order of its definition.
 */
object QosMonitoringReportJson {
    fun toJson(report: QosMonitoringReport): String {
        val properties = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
        report.ulDelays?.let { properties["ulDelays"] = JsonArray(it.map { v -> JsonPrimitive(v) }) }
        report.dlDelays?.let { properties["dlDelays"] = JsonArray(it.map { v -> JsonPrimitive(v) }) }
        report.rtDelays?.let { properties["rtDelays"] = JsonArray(it.map { v -> JsonPrimitive(v) }) }
        report.pdmf?.let { properties["pdmf"] = JsonPrimitive(it) }
        report.ulDataRate?.let { properties["ulDataRate"] = JsonPrimitive(it) }
        report.dlDataRate?.let { properties["dlDataRate"] = JsonPrimitive(it) }
        report.ulAggrDataRate?.let { properties["ulAggrDataRate"] = JsonPrimitive(it) }
        report.dlAggrDataRate?.let { properties["dlAggrDataRate"] = JsonPrimitive(it) }
        report.ulConInfo?.let { properties["ulConInfo"] = JsonPrimitive(it) }
        report.dlConInfo?.let { properties["dlConInfo"] = JsonPrimitive(it) }
        return JsonObject(properties).toString()
    }
}
