package io.github.yunusemrehalil.securai.core

/** Parts of an HTTP request that Securai can inspect. */
public enum class Field {
    /** The request body. */
    BODY,

    /** Request header values. */
    HEADER,

    /** Query-parameter values. */
    PARAM,

    /** All of the above; expands to [BODY], [HEADER], and [PARAM]. */
    ALL,
}
