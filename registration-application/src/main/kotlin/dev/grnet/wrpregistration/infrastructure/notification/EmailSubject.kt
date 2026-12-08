package dev.grnet.wrpregistration.infrastructure.notification

/** Every email of the Register starts with the same tag, so people can filter them. */
internal fun registerEmailSubject(subject: String): String = "[WRP Register] $subject"
