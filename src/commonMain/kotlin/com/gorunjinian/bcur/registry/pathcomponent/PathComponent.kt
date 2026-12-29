package com.gorunjinian.bcur.registry.pathcomponent

import com.gorunjinian.bcur.CborItem
import com.gorunjinian.bcur.registry.asBool
import com.gorunjinian.bcur.registry.asInt
import com.gorunjinian.bcur.registry.asItems

/**
 * Abstract base for BIP32 key path components.
 *
 * Path components are encoded as a flat CBOR array where each component
 * contributes multiple array elements (value + hardened flag).
 */
sealed class PathComponent {

    companion object {
        const val HARDENED_BIT: Int = 0x80000000.toInt()

        /** Encode a list of path components into a CBOR array. */
        fun toCbor(components: List<PathComponent>): CborItem.Array {
            val array = CborItem.Array()
            for (component in components) {
                when (component) {
                    is WildcardPathComponent -> {
                        array.items.add(CborItem.Array())  // empty array = wildcard marker
                        array.items.add(CborItem.Bool(component.hardened))
                    }
                    is RangePathComponent -> {
                        val rangeArray = CborItem.Array()
                        rangeArray.items.add(CborItem.UInt(component.start))
                        rangeArray.items.add(CborItem.UInt(component.end))
                        array.items.add(rangeArray)
                        array.items.add(CborItem.Bool(component.hardened))
                    }
                    is PairPathComponent -> {
                        val pairArray = CborItem.Array()
                        pairArray.items.add(CborItem.UInt(component.external.index))
                        pairArray.items.add(CborItem.Bool(component.external.hardened))
                        pairArray.items.add(CborItem.UInt(component.internal.index))
                        pairArray.items.add(CborItem.Bool(component.internal.hardened))
                        array.items.add(pairArray)
                    }
                    is IndexPathComponent -> {
                        array.items.add(CborItem.UInt(component.index))
                        array.items.add(CborItem.Bool(component.hardened))
                    }
                }
            }
            return array
        }

        /**
         * Decode a list of path components from a CBOR array.
         *
         * @throws IllegalArgumentException when any item is not part of a component
         */
        fun fromCbor(item: CborItem): List<PathComponent> {
            val components = mutableListOf<PathComponent>()
            val items = item.asItems("path components").iterator()
            while (items.hasNext()) {
                val component = items.next()
                components.add(
                    if (component is CborItem.Array) {
                        val sub = component.asItems("path component")
                        when (sub.size) {
                            0 -> WildcardPathComponent(hardenedFlag(items))
                            2 -> RangePathComponent(childIndex(sub[0]), childIndex(sub[1]), hardenedFlag(items))
                            4 -> {
                                val pair = sub.iterator()
                                PairPathComponent(
                                    external = IndexPathComponent(childIndex(pair.next()), hardenedFlag(pair)),
                                    internal = IndexPathComponent(childIndex(pair.next()), hardenedFlag(pair))
                                )
                            }
                            else -> throw IllegalArgumentException("Unknown path component: array of ${sub.size} items")
                        }
                    } else {
                        IndexPathComponent(childIndex(component), hardenedFlag(items))
                    }
                )
            }
            return components
        }

        private fun childIndex(item: CborItem): Int = item.asInt("path component index")

        private fun hardenedFlag(items: Iterator<CborItem>): Boolean {
            require(items.hasNext()) { "Path component without its hardened flag" }
            return items.next().asBool("path component hardened flag")
        }
    }
}
