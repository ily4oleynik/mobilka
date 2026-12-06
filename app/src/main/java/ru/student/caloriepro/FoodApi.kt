package ru.student.caloriepro
import java.net.HttpURLConnection
import java.net.URI
import org.json.JSONObject
data class ImportedFood(val barcode: String,val name: String,val nutrients: Nutrients)
/** Network boundary: no UI objects, bounded timeouts, source values per 100 grams. */
class FoodApi {
    fun lookup(code: String): ImportedFood {
        require(code.length in listOf(8,12,13,14) && code.all(Char::isDigit))
        val connection=URI("https://world.openfoodfacts.org/api/v2/product/$code.json?fields=product_name,product_name_ru,nutriments").toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout=10000;connection.readTimeout=15000
            connection.setRequestProperty("User-Agent","CalorieProStudent/2.0 (Android; educational project)")
            require(connection.responseCode==200)
            val root=JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            require(root.optInt("status")==1)
            val product=root.getJSONObject("product");val n=product.getJSONObject("nutriments")
            val kcal=if(n.has("energy-kcal_100g")) n.getDouble("energy-kcal_100g") else n.getDouble("energy_100g")/4.184
            val value=Nutrients(kcal,n.getDouble("proteins_100g"),n.getDouble("fat_100g"),n.getDouble("carbohydrates_100g"))
            require(value.kcal.isFinite() && value.kcal in 0.0..1000.0)
            require(listOf(value.protein,value.fat,value.carbs).all { it.isFinite() && it in 0.0..100.0 })
            val name=product.optString("product_name_ru").ifBlank { product.optString("product_name") }
            require(name.isNotBlank())
            return ImportedFood(code,name,value)
        } finally { connection.disconnect() }
    }
}
