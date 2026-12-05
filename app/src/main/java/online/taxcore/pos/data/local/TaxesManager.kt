package online.taxcore.pos.data.local

import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.realm.Realm
import io.realm.kotlin.createObject
import io.realm.kotlin.where
import online.taxcore.pos.data.models.TaxItem
import online.taxcore.pos.data.realm.TaxesSettings


object TaxesManager {

    var list: ArrayList<TaxesSettings> = arrayListOf()

    private fun addItem(position: Int, taxes: TaxesSettings) {
        return list.add(position, taxes)
    }

    /** Returns false when the tax rates could not be saved */
    fun replaceActiveTaxItems(taxItems: List<TaxItem>): Boolean {
        val realm = Realm.getDefaultInstance()
        return try {
            realm.executeTransaction {
                // remove a item field
                realm.where<TaxesSettings>().findAll().deleteAllFromRealm()

                // Add a appliedTaxes
                taxItems.forEach { taxItem ->
                    val taxes = realm.createObject<TaxesSettings>()
                    with(taxes) {
                        code = taxItem.label
                        name = taxItem.name
                        rate = taxItem.rate
                        value = taxItem.value
                        categoryType = taxItem.categoryType
                    }
                    addItem(0, taxes)
                }
            }
            true
        } catch (e: Exception) {
            FirebaseCrashlytics.getInstance().recordException(e)
            false
        } finally {
            realm.close()
        }
    }

    fun getAllTaxes(): ArrayList<TaxesSettings> {
        val realm = Realm.getDefaultInstance()
        try {
            realm.executeTransaction {
                list = realm.copyFromRealm(realm.where<TaxesSettings>().findAll()) as ArrayList<TaxesSettings>
            }
            return list
        } catch (e: Exception) {
            print(e)
        } finally {
            realm.close()
        }
        return arrayListOf()
    }

    fun removeAllTaxes() {
        val realm = Realm.getDefaultInstance()
        try {
            realm.executeTransaction {
                // remove a item field
                realm.where<TaxesSettings>().findAll().deleteAllFromRealm()
            }
        } catch (e: Exception) {
            print(e)
        } finally {
            realm.close()
        }
    }
}
