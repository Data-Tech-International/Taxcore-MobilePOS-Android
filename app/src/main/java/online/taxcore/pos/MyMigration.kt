package online.taxcore.pos

import io.realm.DynamicRealm
import io.realm.FieldAttribute
import io.realm.RealmMigration

class MyMigration : RealmMigration {
    override fun migrate(realm: DynamicRealm, oldVersion: Long, newVersion: Long) {
        var version: Long = oldVersion

        // DynamicRealm exposes an editable schema
        val schema = realm.schema

        // v1 -> v3
        // Released builds used schema 1 (2.0.0 - 3.4.0), 2 (3.5.0 - 3.5.1) and 3 (3.5.2+)
        // for taxcore3.realm with the same model, so these steps change nothing
        if (version < 3L) {
            version = 3L
        }

        // v3 -> v4
        // Tax category type is required for v4 tax-excluded amounts.
        // Taxes are refreshed from the SDC status on configuration; until then
        // amount per quantity is known from its currency value ("2"), while a "%" rate
        // can be tax on net or tax on total, so it stays unknown ("") and v4 signing
        // asks for the tax rates to be refreshed.
        if (version == 3L) {
            schema.get("TaxesSettings")
                ?.addField("categoryType", String::class.java, FieldAttribute.REQUIRED)
                ?.transform { taxes ->
                    val categoryType = if (taxes.getString("value") == "%") "" else "2"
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
