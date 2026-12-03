package com.yitiaoshi.core.util

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * 极简 DOM 辅助。海康 SADP、ONVIF 的报文都带不同前缀，
 * 所以匹配时一律按 localName 忽略大小写比较。
 */
object Xml {

    fun parse(text: String): Document? = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            }
        }
        factory.newDocumentBuilder().parse(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))
    }.getOrNull()

    fun parse(bytes: ByteArray): Document? = runCatching {
        String(bytes, Charsets.UTF_8)
    }.getOrNull()?.let(::parse)

    fun Element.name(): String = localName ?: nodeName.substringAfter(':')

    fun Element.child(name: String, ignoreCase: Boolean = true): Element? {
        val nodes = childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element && node.name().equals(name, ignoreCase)) return node
        }
        return null
    }

    fun Element.childText(name: String, ignoreCase: Boolean = true): String? =
        child(name, ignoreCase)?.textContent?.trim()?.takeIf { it.isNotEmpty() }

    /** 依次尝试多个候选标签（不同固件大小写/命名不一致）。 */
    fun Element.childTextAny(vararg names: String): String? =
        names.firstNotNullOfOrNull { childText(it) }

    fun Element.childElements(): List<Element> {
        val nodes = childNodes
        val out = ArrayList<Element>(nodes.length)
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element) out.add(node)
        }
        return out
    }

    fun Element.childrenNamed(name: String, ignoreCase: Boolean = true): List<Element> =
        childElements().filter { it.name().equals(name, ignoreCase) }

    fun Element.attr(name: String, ignoreCase: Boolean = true): String? {
        val attrs = attributes ?: return null
        for (i in 0 until attrs.length) {
            val attr = attrs.item(i)
            if (attr.nodeName.equals(name, ignoreCase) || attr.localName?.equals(name, ignoreCase) == true) {
                return attr.nodeValue
            }
        }
        return null
    }

    /** 深度优先查找所有指定 localName 的后代（含自身之后的任意层级）。 */
    fun Element.descendants(name: String? = null): List<Element> {
        val out = ArrayList<Element>()
        fun walk(parent: Element) {
            val nodes = parent.childNodes
            for (i in 0 until nodes.length) {
                val node = nodes.item(i)
                if (node is Element) {
                    if (name == null || node.name().equals(name, true)) out.add(node)
                    walk(node)
                }
            }
        }
        walk(this)
        return out
    }

    fun Document.descendants(name: String? = null): List<Element> =
        documentElement?.descendants(name) ?: emptyList()

    fun Document.firstDescendant(name: String): Element? = descendants(name).firstOrNull()

    fun Element.textOrNull(): String? = textContent?.trim()?.takeIf { it.isNotEmpty() }

    /** 仅用于调试：把 Document 转成紧凑字符串。 */
    fun Document.toText(): String = (documentElement as? Node)?.let { node ->
        val transformer = javax.xml.transform.TransformerFactory.newInstance().newTransformer()
        val writer = java.io.StringWriter()
        transformer.transform(javax.xml.transform.dom.DOMSource(node), javax.xml.transform.stream.StreamResult(writer))
        writer.toString()
    } ?: ""
}
