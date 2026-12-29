package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/*
 * How the `fromCbor` decoders read CBOR. A UR comes from whoever shows the QR code, so anything a
 * decoder does not understand is refused, never skipped or guessed at: a skipped item is one that
 * another reader of the same UR may well act on. Every refusal is an IllegalArgumentException.
 *
 * [what] names the item being read, for the error message.
 */

/**
 * Refuses this item if it is tagged, unless with exactly one tag, that of one of the [allowed] types.
 *
 * No tag is fine even where the specifications ask for one: the field it is in says what it is, and
 * hummingbird, for one, leaves out the tag on the coin info of an address.
 */
internal fun CborItem.requireTag(what: String, vararg allowed: RegistryType) {
    if (tags.isEmpty()) return
    val tag = tags.singleOrNull()
    require(tag != null && allowed.any { it.tag?.toULong() == tag }) { "Unexpected CBOR tags on $what: $tags" }
}

/**
 * The entries of this map by key, where the keys are integers from 1 to [lastKey]. Unknown and
 * repeated keys are refused. The map may carry the tag of one of the [allowed] types.
 */
internal fun CborItem.toFields(what: String, lastKey: Int, vararg allowed: RegistryType): Map<Int, CborItem> {
    requireTag(what, *allowed)
    require(this is CborItem.Map) { "$what must be a CBOR map" }
    val fields = mutableMapOf<Int, CborItem>()
    for ((k, v) in entries) {
        val key = k.asInt("$what key")
        require(key in 1..lastKey) { "Unknown key in $what: $key" }
        require(fields.put(key, v) == null) { "Repeated key in $what: $key" }
    }
    return fields
}

/** An unsigned integer up to [max]. */
internal fun CborItem.asULong(what: String, max: ULong): ULong {
    requireTag(what)
    require(this is CborItem.UInt) { "$what must be a CBOR unsigned integer" }
    require(value <= max) { "$what is out of range: $value" }
    return value
}

internal fun CborItem.asInt(what: String, max: Int = Int.MAX_VALUE): Int = asULong(what, max.toULong()).toInt()

/** A key fingerprint: 32 bits as an unsigned integer, returned as 4 bytes. */
internal fun CborItem.asFingerprint(what: String): ByteArray =
    RegistryItem.uLongToFingerprint(asULong(what, UInt.MAX_VALUE.toULong()), 4)

internal fun CborItem.asBool(what: String): Boolean {
    requireTag(what)
    require(this is CborItem.Bool) { "$what must be a CBOR boolean" }
    return value
}

internal fun CborItem.asText(what: String): String {
    requireTag(what)
    require(this is CborItem.Text) { "$what must be a CBOR text string" }
    return value
}

/** A byte string, which may carry the tag of one of the [allowed] types. */
internal fun CborItem.asBytes(what: String, vararg allowed: RegistryType): ByteArray {
    requireTag(what, *allowed)
    require(this is CborItem.Bytes) { "$what must be a CBOR byte string" }
    return value
}

internal fun CborItem.asItems(what: String): List<CborItem> {
    requireTag(what)
    require(this is CborItem.Array) { "$what must be a CBOR array" }
    return items
}
