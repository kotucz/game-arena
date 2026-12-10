package cz.kotu.gamearena.model

import kotlinx.serialization.Serializable
import kotlin.jvm.JvmInline

@Serializable
@JvmInline
value class FirebaseUid(val value: String) {
    override fun toString(): String = value
}
