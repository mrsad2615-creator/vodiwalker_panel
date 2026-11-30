package com.hadaf.app.domain

/** Original short passages. They are practice materials, not validated assessment forms. */
data class ReadingMaterial(
    val passageEn: String, val passageFa: String,
    val questionEn: String, val questionFa: String,
    val choicesEn: List<String>, val choicesFa: List<String>, val correctIndex: Int
)
object ReadingMaterials {
    val items = listOf(
        ReadingMaterial(
            "A community garden opened beside the library. Neighbors planted herbs and shared the harvest. Each Saturday, volunteers water the beds together.",
            "در کنار کتابخانه یک باغچه عمومی ساخته شد. همسایه‌ها سبزی کاشتند و محصول را با هم تقسیم کردند. داوطلبان هر شنبه با هم باغچه را آبیاری می‌کنند.",
            "Where is the garden?", "باغچه کجاست؟",
            listOf("Beside the library", "Inside a school", "On a rooftop"),
            listOf("کنار کتابخانه", "داخل مدرسه", "روی پشت‌بام"), 0),
        ReadingMaterial(
            "Mina repaired an old bicycle with her grandfather. They replaced the worn chain and checked the brakes. The next morning she rode it to the market.",
            "مینا با پدربزرگش یک دوچرخه قدیمی را تعمیر کرد. آن‌ها زنجیر فرسوده را عوض کردند و ترمزها را بررسی کردند. صبح روز بعد او با دوچرخه به بازار رفت.",
            "What did they replace?", "آن‌ها چه چیزی را عوض کردند؟",
            listOf("The bell", "The chain", "The seat"),
            listOf("زنگ", "زنجیر", "زین"), 1),
        ReadingMaterial(
            "A small museum changed its opening hours in winter. It now opens at noon and closes at five. On Mondays, the museum remains closed.",
            "یک موزه کوچک ساعت کاری خود را در زمستان تغییر داد. اکنون ظهر باز می‌شود و ساعت پنج بسته می‌شود. موزه در روزهای دوشنبه تعطیل است.",
            "When is the museum closed all day?", "موزه در کدام روز تمام روز تعطیل است؟",
            listOf("Saturday", "Wednesday", "Monday"),
            listOf("شنبه", "چهارشنبه", "دوشنبه"), 2)
    )
}
