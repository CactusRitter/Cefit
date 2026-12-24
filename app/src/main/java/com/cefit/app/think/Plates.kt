package com.cefit.app.think

import com.cefit.app.data.Look
import com.cefit.app.data.Tag
import com.cefit.app.files.Csv

/** What a dish is likely to be from its name and ingredients, in Spanish, English or German: how to draw it and what it has. */
object Plates {
    // The first that fits wins, so what gives a dish its look goes before what only is in it. Beginnings of words, without accents.
    private val looks = listOf(
        Look.SWEET to "tarta pastel bizcocho galleta brownie flan helado postre cake cookie dessert kuchen kekse torte schmarrn strudel muffin magdalena churro",
        Look.SOUP to "sopa crema caldo gazpacho soup broth suppe brühe", Look.LENTILS to "lenteja lentil linsen", Look.CHILI to "chili alubia frijol judias bohnen beans bolones",
        Look.CHICKPEAS to "garbanzo hummus chickpea kichererbs", Look.PASTA to "pasta espagueti macarron tallarin lasana noquis spaghetti noodle nudel penne spatzle lasagn gnocchi",
        Look.RICE to "arroz paella risotto rice reis", Look.EGG to "huevo tortilla revuelto omelet egg eier ei ruhrei", Look.YOGURT to "yogur skyr avena joghurt yogurt yoghurt porridge oat haferflocken musli",
        Look.FISH to "pescado salmon merluza bacalao atun gamba lubina dorada fish tuna cod prawn shrimp fisch lachs thunfisch garnele", Look.SALAD to "ensalada salad salat bowl",
        Look.CHICKEN to "pollo pavo chicken turkey hahnchen huhn pute salteado wok curry", Look.ROAST to "horno asado carne cerdo ternera patata roast beef pork potato braten schwein rind kartoffel schnitzel gulasch",
        Look.BREAD to "bocadillo pan pizza tostada sandwich bread toast brot flammkuchen burger wrap", Look.FRUIT to "fruta manzana platano macedonia fruit apple obst apfel",
    ).map { (look, words) -> look to words.split(' ') }
    private val tags = listOf(
        Tag.PROTEIN to "pollo pavo carne ternera cerdo pescado salmon atun merluza bacalao gamba huevo lenteja garbanzo alubia tofu skyr yogur requeson chicken turkey beef pork fish tuna prawn egg lentil chickpea beans yogurt hahnchen huhn pute rind schwein hackfleisch fisch lachs thunfisch eier linsen kichererbsen bohnen quark skyr joghurt",
        Tag.VEG to "verdura brocoli zanahoria pimiento cebolla tomate calabac berenjena espinaca champinon ensalada lechuga puerro repollo coliflor vegetable broccoli carrot pepper onion tomato courgette spinach mushroom salad leek cabbage gemuse karotte paprikaschote zwiebel tomaten zucchini spinat champignon salat lauch kohl brokkoli",
        Tag.CARB to "arroz pasta pan patata fideo espagueti macarron cuscus avena rice bread potato noodle spaghetti couscous oat reis nudel brot kartoffel haferflocken spatzle",
        Tag.SWEET to "azucar chocolate miel mermelada tarta galleta sugar honey jam cake cookie zucker schokolade honig kuchen",
    ).map { (tag, words) -> tag to words.split(' ') }

    private fun words(text: String) = Regex("\\p{L}+").findAll(Csv.plain(text)).map { it.value }.toList()
    /** German says last what a thing is: Apfelkuchen is a cake and not an apple. */
    private val endings = setOf("kuchen", "torte", "kekse")
    /** Short ones must be the whole word: "pan" is not in "pancetta", nor "ei" in "eine". */
    private fun fits(word: String, wanted: String) = if (wanted.length <= 4) word == wanted || word == wanted + "s" || word == wanted + "es" else word.startsWith(wanted) || (wanted in endings && word.endsWith(wanted))

    fun look(name: String, ingredients: List<String> = emptyList()): Look {
        fun of(text: String) = words(text).let { all -> looks.firstOrNull { (_, wanted) -> all.any { w -> wanted.any { fits(w, it) } } }?.first }
        // What is in it only counts from the first lines: nobody draws a stew for its pinch of sugar.
        return of(name) ?: ingredients.take(4).firstNotNullOfOrNull { of(Ingredients.read(it).name)?.takeIf { l -> l != Look.SWEET && l != Look.SOUP } } ?: Look.SALAD
    }

    fun tags(name: String, ingredients: List<String> = emptyList()): Set<Tag> {
        val all = words(name) + ingredients.flatMap { words(Ingredients.read(it).name) }
        val sweet = look(name) == Look.SWEET
        return tags.filter { (tag, wanted) -> (tag != Tag.SWEET || sweet) && (!sweet || tag == Tag.SWEET) && all.any { w -> wanted.any { fits(w, it) } } || (tag == Tag.SWEET && sweet) }.map { it.first }.toSet()
    }
}
