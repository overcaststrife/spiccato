package com.overcast.spiccato.kennebec

import android.net.Uri
import java.io.File

fun audioFixture(name: String): Uri =
    Uri.fromFile(File(checkNotNull(object {}.javaClass.getResource("/audio/$name")).toURI()))
