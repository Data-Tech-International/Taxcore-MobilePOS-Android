package online.taxcore.pos.data.models

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * TaxCore SDC error body, the same in all protocol versions:
 * { "message": "...", "modelState": [ { "property": "...", "errors": ["2805"] } ] }
 */
class ErrorResponse(
    val message: String?,
    val modelState: List<ModelStateError>
) {

    class ModelStateError(val property: String, val errors: List<String>)

    val errorCodes: List<String>
        get() = modelState.flatMap { it.errors }

    companion object {

        /**
         * Returns null when the body is not a JSON object (HTML error page, empty body).
         * Field names are matched case-insensitively (message/Message, modelState/ModelState).
         */
        fun parse(body: String?): ErrorResponse? {
            if (body.isNullOrBlank()) return null

            val json = try {
                JsonParser.parseString(body)
            } catch (e: RuntimeException) {
                return null
            }

            if (!json.isJsonObject) return null
            val root = json.asJsonObject

            val message = root.field("message")?.stringOrNull()

            val modelState = root.field("modelState")
                ?.takeIf { it.isJsonArray }
                ?.asJsonArray
                ?.mapNotNull { entry ->
                    if (!entry.isJsonObject) return@mapNotNull null
                    val entryObject = entry.asJsonObject

                    val property = entryObject.field("property")?.stringOrNull().orEmpty()
                    val errors = entryObject.field("errors")
                        ?.takeIf { it.isJsonArray }
                        ?.asJsonArray
                        ?.mapNotNull { it.stringOrNull() }
                        .orEmpty()

                    ModelStateError(property, errors)
                }
                .orEmpty()

            return ErrorResponse(message, modelState)
        }

        private fun JsonObject.field(name: String): JsonElement? =
            entrySet().firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

        private fun JsonElement.stringOrNull(): String? =
            if (isJsonPrimitive) asString else null
    }
}
