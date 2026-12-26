package org.barqos.apps.core

/** Languages that have digits of their own beside 123, as Unicode names them. ../../digits/digits.cpp has the same list. */
object OwnDigits {
    const val WESTERN = "latn"

    private val ALL = listOf(
        "arab" to "ar ckb sd", "arabext" to "fa ks ps ur", "beng" to "as bn mni", "deva" to "bho brx doi hi kok mai mr ne sa", "gujr" to "gu", "guru" to "pa",
        "khmr" to "km", "knda" to "kn", "laoo" to "lo", "mlym" to "ml", "mymr" to "my", "orya" to "or", "tamldec" to "ta", "telu" to "te", "thai" to "th",
        "tibt" to "dz",
    ).flatMap { (digits, languages) -> languages.split(' ').map { it to digits } }.toMap()

    val languages get() = ALL.keys

    fun of(language: String): String? = ALL[language]
}
