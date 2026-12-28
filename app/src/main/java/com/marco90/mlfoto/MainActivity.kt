package com.marco90.mlfoto

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.marco90.mlfoto.backup.Backup
import com.marco90.mlfoto.backup.BackupJob
import com.marco90.mlfoto.backup.RemoteDelete
import com.marco90.mlfoto.data.Albums
import com.marco90.mlfoto.data.HomeFolders
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Places
import com.marco90.mlfoto.data.Server
import com.marco90.mlfoto.ui.AppRoot

class MLApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        Library.init(this)
        com.marco90.mlfoto.data.Stacks.init(this)
        com.marco90.mlfoto.data.Texts.init(this)
        HomeFolders.init(this)
        Places.init(this)
        Albums.init(this)
        com.marco90.mlfoto.data.SmartAlbums.init(this)
        Server.init(this)
        Backup.init(this)
        RemoteDelete.init(this)
        BackupJob.apply(this)
    }

    // Anteprime anche per i video
    override fun newImageLoader() = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()) }
        .crossfade(true)
        .build()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) AppUpdate.checkQuietly(this)
        enableEdgeToEdge()
        setContent { AppRoot() }
    }
}
