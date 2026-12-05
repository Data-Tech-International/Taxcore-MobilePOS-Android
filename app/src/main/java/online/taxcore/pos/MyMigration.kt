package online.taxcore.pos

import io.realm.DynamicRealm
import io.realm.FieldAttribute
import io.realm.RealmMigration

class MyMigration : RealmMigration {
    override fun migrate(realm: DynamicRealm, oldVersion: Long, newVersion: Long) {
        var version: Long = oldVersion

        // DynamicRealm exposes an editable schema
        val schema = realm.schema

        // v3 -> v4
        // Tax category type is required for v4 tax-excluded amounts.
        // Taxes are refreshed from the SDC status on configuration; until then
        // derive it from the stored value: amount per quantity has a currency, others "%".
        if (version == 3L) {
            schema.get("TaxesSettings")
                ?.addField("categoryType", String::class.java, FieldAttribute.REQUIRED)
                ?.transform { taxes ->
                    val categoryType = if (taxes.getString("value") == "%") "0" else "2"
                    taxes.setString("categoryType", categoryType)
                }

            // Optional v4 item additional fields
            schema.get("Item")
                ?.addField("unit", String::class.java)
                ?.addField("itemCode", String::class.java)
            version++
        }
    }
}
