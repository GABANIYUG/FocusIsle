package com.yug.focusisle.debug

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yug.focusisle.MainActivity

@Composable
fun DebugToolsScreen(
    viewModel: DebugToolsViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var isDemo by remember { mutableStateOf(viewModel.isDemoMode()) }
    val statusMsg by viewModel.statusMessage.collectAsState()
    var showResetConfirm by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Color(0xFFF7F5EC)
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onBack) {
                        Text("← Back", color = Color(0xFF304D38))
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "🛠️ Developer Tools",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF304D38)
                    )
                }
            }

            statusMsg?.let { msg ->
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFFFFE9B5)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(text = "Developer Notice", fontWeight = FontWeight.Bold, color = Color(0xFF805C20))
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = msg, fontSize = 13.sp, color = Color(0xFF304D38))
                            TextButton(onClick = { viewModel.clearStatus() }) {
                                Text("Dismiss", color = Color(0xFF486B52))
                            }
                        }
                    }
                }
            }

            // Section A: Database Mode
            item {
                DebugSectionCard(title = "Section A — Database Mode") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isDemo) "Current: Demo Data" else "Current: Real Data",
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF304D38)
                            )
                            Text(
                                text = if (isDemo) "Using focusisle_demo_database" else "Using focusisle_database",
                                fontSize = 12.sp,
                                color = Color.Gray
                            )
                        }
                        Button(
                            onClick = {
                                val nextMode = !isDemo
                                viewModel.setDemoMode(nextMode)
                                isDemo = nextMode
                                val intent = Intent(context, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                }
                                context.startActivity(intent)
                                if (context is Activity) {
                                    context.finish()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF486B52))
                        ) {
                            Text(if (isDemo) "Switch to Real" else "Switch to Demo")
                        }
                    }
                }
            }

            // Section B: Demo Profile
            item {
                DebugSectionCard(title = "Section B — Demo Profile") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = isDemo,
                            onClick = { viewModel.loadCompleteDemoProfile() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF486B52)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Load Complete Demo Profile")
                        }
                        OutlinedButton(
                            enabled = isDemo,
                            onClick = { showResetConfirm = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Reset Demo Data", color = Color.Red)
                        }
                    }
                }
            }

            // Section C: Economy Testing
            item {
                DebugSectionCard(title = "Section C — Economy Testing") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            enabled = isDemo,
                            onClick = { viewModel.addSunlight(100) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF805C20)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("+100 ☀️")
                        }
                        Button(
                            enabled = isDemo,
                            onClick = { viewModel.addSunlight(500) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF805C20)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("+500 ☀️")
                        }
                    }
                }
            }

            // Section D: Island Testing
            item {
                DebugSectionCard(title = "Section D — Island Testing") {
                    Button(
                        enabled = isDemo,
                        onClick = { viewModel.triggerLevelUpCelebration() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF486B52)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Trigger Level-Up Celebration Preview")
                    }
                }
            }

            // Section E: Timer Testing
            item {
                DebugSectionCard(title = "Section E — Timer Testing") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                enabled = isDemo,
                                onClick = { viewModel.simulateCompletedSession(15) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF486B52)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Simulate 15m")
                            }
                            Button(
                                enabled = isDemo,
                                onClick = { viewModel.simulateCompletedSession(25) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF486B52)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Simulate 25m")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                enabled = isDemo,
                                onClick = { viewModel.simulateCompletedSession(45) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF486B52)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Simulate 45m")
                            }
                            Button(
                                enabled = isDemo,
                                onClick = { viewModel.simulateCompletedSession(60) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF486B52)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Simulate 60m")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset Demo Data?", fontWeight = FontWeight.Bold) },
            text = { Text("This will clear all demo sessions, profile progress, and placed items.") },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        viewModel.resetDemoData()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                ) {
                    Text("Confirm Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun DebugSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF304D38)
            )
            content()
        }
    }
}
