package com.xnotes.format

import java.io.InputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * Single hardened DOM parser factory for every XML document the app reads from
 * untrusted files or peers. DOCTYPE declarations (and with them internal/external
 * entity expansion) are rejected outright; external DTDs, entities and XInclude
 * are disabled and secure processing is on. Any unsupported feature throws, so
 * callers fail closed (empty/ignored result) instead of falling back to defaults.
 */
object HardenedXml {
    fun newDocumentBuilder(): DocumentBuilder {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = true
        f.isXIncludeAware = false
        f.isExpandEntityReferences = false
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        f.setFeature("http://xml.org/sax/features/external-general-entities", false)
        f.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        runCatching { f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
        runCatching { f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "") }
        val builder = f.newDocumentBuilder()
        builder.setErrorHandler(null)
        return builder
    }

    fun parse(bytes: ByteArray): Element = newDocumentBuilder().parse(bytes.inputStream()).documentElement

    fun parse(input: InputStream): Element = newDocumentBuilder().parse(input).documentElement
}
