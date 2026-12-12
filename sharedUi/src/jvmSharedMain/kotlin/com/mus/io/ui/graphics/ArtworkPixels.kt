package com.nejuni.juni.ui.graphics

import androidx.compose.ui.graphics.ImageBitmap

/**
 * Pixel access to artwork, for the backdrops and palettes that read covers back
 * colour by colour. Compose reads pixels on every platform
 * ([ImageBitmap.readPixels]); what differs is getting a decoded Coil image into
 * an [ImageBitmap] and building one back out of pixels.
 */

/** An ARGB_8888 bitmap of [width] x [height] from packed ARGB [pixels]. */
expect fun imageBitmapOf(pixels: IntArray, width: Int, height: Int): ImageBitmap

/** Every pixel of [image], packed ARGB, row by row. */
fun ImageBitmap.argbPixels(): IntArray =
    IntArray(width * height).also { readPixels(it) }

/** One colour the palette found, and how much of the image it covers. */
class Swatch(val rgb: Int, val population: Int)

/**
 * The colours androidx Palette would find in [image]: up to [maxColors]
 * swatches, with its default filter (near-black, near-white, the red I-line)
 * unless [clearFilters].
 */
expect fun paletteSwatches(image: ImageBitmap, maxColors: Int, clearFilters: Boolean): List<Swatch>
