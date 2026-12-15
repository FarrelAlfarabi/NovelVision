package com.novelvision.core.parser

/** Every way an import can fail that the user should be told about in plain words. */
sealed class BookImportException(message: String) : Exception(message) {
    class DrmProtected : BookImportException(
        "This book is locked with DRM. NovelVision can only open DRM-free EPUB or TXT files."
    )
    class NotABook(detail: String) : BookImportException("This file could not be read as a book ($detail).")
    class TooLarge : BookImportException("This file is too large to open.")
    class Empty : BookImportException("No readable text was found in this file.")
    class Unsupported(ext: String) : BookImportException("Files of type .$ext are not supported. Use EPUB or TXT.")
}
