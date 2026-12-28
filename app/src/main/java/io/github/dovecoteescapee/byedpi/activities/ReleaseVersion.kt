package io.github.dovecoteescapee.byedpi.activities

internal fun newerVersion(tag: String, installed: Int): Int? {
    require(tag.matches(Regex("v[1-9][0-9]*")))
    return tag.drop(1).toInt().takeIf { it > installed }
}
