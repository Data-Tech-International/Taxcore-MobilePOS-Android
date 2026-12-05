package online.taxcore.pos.data.realm

import io.realm.RealmList
import io.realm.RealmObject
import io.realm.annotations.PrimaryKey
import java.util.UUID

open class Item : RealmObject() {
    @PrimaryKey
    var uuid: String = UUID.randomUUID().toString()
    var name = ""
    var tax: RealmList<Taxes> = RealmList()
    var barcode: String = ""
    var price: Double = 0.0
    var quantity: Double = 1.0
    var type = "Catalog"
    var unit: String? = null
    var itemCode: String? = null

    var isSelected: Boolean = false

    var isFavorite: Boolean = false

}
