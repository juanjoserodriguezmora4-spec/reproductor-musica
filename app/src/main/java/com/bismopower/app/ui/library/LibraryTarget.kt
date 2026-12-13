package com.bismopower.app.ui.library

/**
 * Pedido para abrir algo de la Biblioteca desde otra pantalla (por ejemplo "Abrir álbum" en el
 * menú del reproductor). Se pone en `AppContainer.libraryTarget`: `BismoRoot` cambia a la
 * pestaña Biblioteca y cierra el reproductor, y `LibraryScreen` lo abre y lo borra.
 */
sealed interface LibraryTarget {
    data class Album(
        val id: Long,
        val title: String,
        val artist: String,
    ) : LibraryTarget

    data class Artist(
        val name: String,
    ) : LibraryTarget

    data class Folder(
        val path: String,
    ) : LibraryTarget
}
