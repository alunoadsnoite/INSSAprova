package com.inssaprova.app.data

import java.security.MessageDigest
import java.util.Date

internal const val QUESTION_BANK_MANIFEST_SCHEMA = 1
internal const val QUESTION_BANK_MAX_TOTAL = 100_000
internal const val QUESTION_BANK_MAX_PACK_COUNT = 1_000
internal const val QUESTION_BANK_MAX_PACK_QUESTIONS = 150

private val HEX_64 = Regex("^[a-f0-9]{64}$")
private val PACK_ID = Regex("^[A-Za-z0-9._-]{1,64}$")

internal data class QuestionBankManifestPack(
    val packId: String,
    val hash: String,
    val count: Int,
    val index: Int,
    val firstId: Int,
    val lastId: Int,
    val bytes: Long,
) {
    /**
     * Pack documents are content addressed. A stable [packId] keeps the logical
     * pack in place while [hash] makes every published content version immutable.
     */
    val documentId: String get() = "${packId}_$hash"
}

internal data class QuestionBankManifest(
    val manifestVersion: String,
    val schemaVersion: Int,
    val contentVersion: String,
    val total: Int,
    val packCount: Int,
    val generatedAt: Long?,
    val minAppVersionCode: Int,
    val packs: List<QuestionBankManifestPack>,
) {
    fun validate(appVersionCode: Int) {
        require(manifestVersion.matches(HEX_64)) { "manifestVersion inválido." }
        require(schemaVersion == QUESTION_BANK_MANIFEST_SCHEMA) {
            "Schema de manifesto incompatível."
        }
        require(contentVersion.matches(HEX_64)) { "version inválida." }
        require(total in 1..QUESTION_BANK_MAX_TOTAL) { "total inválido." }
        require(packCount in 1..QUESTION_BANK_MAX_PACK_COUNT) { "packCount inválido." }
        require(packCount <= total) { "packCount maior que total." }
        require(minAppVersionCode in 0..Int.MAX_VALUE) { "minAppVersionCode inválido." }
        require(packs.size == packCount) { "Manifesto incompleto: packCount divergente." }
        require(packs.map { it.index }.toSet().size == packs.size) {
            "Manifesto com índices de pacote duplicados."
        }
        require(packs.map { it.packId }.toSet().size == packs.size) {
            "Manifesto com IDs de pacote duplicados."
        }
        require(packs.all { it.index in 0 until packCount }) {
            "Manifesto com índice de pacote fora da faixa."
        }
        require(packs.all { it.packId.matches(PACK_ID) }) {
            "Manifesto com ID de pacote inválido."
        }
        require(packs.all { it.hash.matches(HEX_64) }) {
            "Manifesto com hash de pacote inválido."
        }
        require(packs.all { it.count in 1..QUESTION_BANK_MAX_PACK_QUESTIONS }) {
            "Manifesto com contagem de pacote inválida."
        }
        require(packs.all { it.firstId > 0 && it.lastId >= it.firstId }) {
            "Manifesto com faixa de IDs inválida."
        }
        require(packs.all { it.bytes >= 0 }) { "Manifesto com tamanho inválido." }
        require(packs.sumOf { it.count } == total) {
            "Manifesto incompleto: soma dos pacotes difere do total."
        }
        require(minAppVersionCode <= appVersionCode) {
            "Esta versão do aplicativo não suporta o manifesto publicado."
        }
    }

    companion object {
        fun fromMap(data: Map<String, Any?>): QuestionBankManifest {
            val packsValue = data["packs"] as? List<*>
                ?: throw IllegalArgumentException("Manifesto sem lista de pacotes.")
            val packs = packsValue.mapIndexed { position, raw ->
                val map = raw as? Map<*, *>
                    ?: throw IllegalArgumentException("Pacote inválido na posição $position.")
                @Suppress("UNCHECKED_CAST")
                packFromMap(map as Map<String, Any?>)
            }
            return QuestionBankManifest(
                manifestVersion = data.string("manifestVersion"),
                schemaVersion = data.int("schemaVersion"),
                contentVersion = data.string("version", "contentVersion"),
                total = data.int("total"),
                packCount = data.int("packCount"),
                generatedAt = data.millis("generatedAt"),
                minAppVersionCode = data.optionalInt("minAppVersionCode") ?: 0,
                packs = packs,
            )
        }

        private fun packFromMap(data: Map<String, Any?>): QuestionBankManifestPack =
            QuestionBankManifestPack(
                packId = data.string("id", "packId"),
                hash = data.string("hash"),
                count = data.int("count"),
                index = data.int("index"),
                firstId = data.int("firstId"),
                lastId = data.int("lastId"),
                bytes = data.optionalLong("bytes") ?: 0L,
            )

        private fun Map<String, Any?>.value(vararg names: String): Any? =
            names.firstNotNullOfOrNull { this[it] }

        private fun Map<String, Any?>.string(vararg names: String): String =
            value(*names) as? String
                ?: throw IllegalArgumentException("Campo obrigatório ausente: ${names.first()}.")

        private fun Map<String, Any?>.int(name: String): Int =
            optionalInt(name)
                ?: throw IllegalArgumentException("Campo obrigatório ausente: $name.")

        private fun Map<String, Any?>.optionalInt(name: String): Int? {
            val value = this[name] ?: return null
            return (value as? Number)?.toLong()?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
                ?: throw IllegalArgumentException("Campo numérico inválido: $name.")
        }

        private fun Map<String, Any?>.optionalLong(name: String): Long? {
            val value = this[name] ?: return null
            return (value as? Number)?.toLong()
                ?: throw IllegalArgumentException("Campo numérico inválido: $name.")
        }

        private fun Map<String, Any?>.millis(name: String): Long? = when (val value = this[name]) {
            null -> null
            is Number -> value.toLong()
            is Date -> value.time
            is com.google.firebase.Timestamp -> value.toDate().time
            else -> throw IllegalArgumentException("Data inválida: $name.")
        }
    }
}

internal fun sha256Hex(raw: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(raw.toByteArray(Charsets.UTF_8))
        .joinToString(separator = "") { byte -> "%02x".format(byte) }
