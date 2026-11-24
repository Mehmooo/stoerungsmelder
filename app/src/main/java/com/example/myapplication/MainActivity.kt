package com.example.myapplication

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.ui.LoginScreen
import com.example.myapplication.ui.StoerungScreen
import com.example.myapplication.ui.StoerungViewModel
import com.example.myapplication.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    val viewModel: StoerungViewModel = viewModel()
                    val zustand by viewModel.zustand.collectAsStateWithLifecycle()
                    val modifier = Modifier.padding(innerPadding)

                    // Ohne Anmeldung gibt es nur den Login-Bildschirm
                    if (zustand.angemeldet) {
                        StoerungScreen(
                            zustand = zustand,
                            onMelden = viewModel::melden,
                            onAktualisieren = viewModel::ladeMeldungen,
                            onAbmelden = viewModel::abmelden,
                            modifier = modifier
                        )
                    } else {
                        LoginScreen(
                            authLaeuft = zustand.authLaeuft,
                            fehler = zustand.fehler,
                            onAnmelden = viewModel::anmelden,
                            onRegistrieren = viewModel::registrieren,
                            modifier = modifier
                        )
                    }
                }
            }
        }
    }
}
