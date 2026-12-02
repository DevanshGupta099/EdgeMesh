package com.edgemesh.app.feature.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.edgemesh.app.core.designsystem.EdgeMeshColors
import com.edgemesh.app.core.designsystem.EdgeMeshMonoStyles
import com.edgemesh.app.core.designsystem.EdgeMetricCard
import com.edgemesh.app.core.designsystem.StatusBadge
import com.edgemesh.app.data.local.prefs.UserRole

@Composable
fun AuthScreen(
    viewModel: AuthViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(EdgeMeshColors.ObsidianBg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusBadge(
                label = "EDGEMESH FIELD NODE • ${state.deviceId}",
                color = EdgeMeshColors.CoolCyan,
            )
            Text(
                text = if (state.isCreateAccountMode) {
                    "Provision Field Account"
                } else {
                    "EdgeMesh Operator Sign In"
                },
                style = MaterialTheme.typography.headlineSmall,
                color = EdgeMeshColors.TextPrimary,
            )
            Text(
                text = "Authenticate with your organization workspace or start immediately in Offline Field Mode.",
                style = MaterialTheme.typography.bodySmall,
                color = EdgeMeshColors.TextSecondary,
            )
        }

        EdgeMetricCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = EdgeMeshColors.HairlineBorder,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AuthModeTab(
                    label = "SIGN IN",
                    selected = !state.isCreateAccountMode,
                    onClick = {
                        if (state.isCreateAccountMode) viewModel.toggleCreateAccountMode()
                    },
                    modifier = Modifier.weight(1f),
                )
                AuthModeTab(
                    label = "CREATE ACCOUNT",
                    selected = state.isCreateAccountMode,
                    onClick = {
                        if (!state.isCreateAccountMode) viewModel.toggleCreateAccountMode()
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            AuthTextField(
                value = state.email,
                onValueChange = viewModel::onEmailChange,
                label = "Operator Email",
            )
            Spacer(modifier = Modifier.height(10.dp))

            AuthTextField(
                value = state.password,
                onValueChange = viewModel::onPasswordChange,
                label = "Password (min 6 chars)",
                isPassword = true,
            )
            Spacer(modifier = Modifier.height(10.dp))

            AuthTextField(
                value = state.orgId,
                onValueChange = viewModel::onOrgIdChange,
                label = "Organization Code",
            )
            Spacer(modifier = Modifier.height(10.dp))

            AuthTextField(
                value = state.gatewayUrl,
                onValueChange = viewModel::onGatewayUrlChange,
                label = "Gateway URL (Optional)",
            )

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "OPERATOR ROLE",
                style = MaterialTheme.typography.labelSmall,
                color = EdgeMeshColors.TextSecondary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                UserRole.entries.forEach { role ->
                    val selected = role == state.selectedRole
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (selected) {
                                    EdgeMeshColors.CoolCyan.copy(alpha = 0.16f)
                                } else {
                                    EdgeMeshColors.ObsidianBg.copy(alpha = 0.6f)
                                },
                            )
                            .border(
                                1.dp,
                                if (selected) EdgeMeshColors.CoolCyan else EdgeMeshColors.HairlineBorder,
                                RoundedCornerShape(8.dp),
                            )
                            .clickable { viewModel.onSelectRole(role) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = role.name.replace('_', ' '),
                            style = EdgeMeshMonoStyles.HudReadout,
                            color = if (selected) EdgeMeshColors.CoolCyan else EdgeMeshColors.TextSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }

            state.errorMessage?.let { error ->
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = EdgeMeshColors.SignalCrimson,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = viewModel::submitCredentials,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EdgeMeshColors.ElectricEmerald,
                    contentColor = Color(0xFF06130E),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
            ) {
                Text(
                    text = if (state.isCreateAccountMode) {
                        "CREATE ACCOUNT & ENTER"
                    } else {
                        "SIGN IN TO WORKSPACE"
                    },
                    style = EdgeMeshMonoStyles.HudReadout.copy(fontWeight = FontWeight.Bold),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HorizontalDivider(modifier = Modifier.weight(1f), color = EdgeMeshColors.HairlineBorder)
            Text(
                text = "OR",
                style = MaterialTheme.typography.labelSmall,
                color = EdgeMeshColors.TextMuted,
            )
            HorizontalDivider(modifier = Modifier.weight(1f), color = EdgeMeshColors.HairlineBorder)
        }

        EdgeMetricCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = EdgeMeshColors.PrecisionAmber.copy(alpha = 0.55f),
        ) {
            Text(
                text = "AIR-GAPPED / OFFLINE OPERATION",
                style = MaterialTheme.typography.labelSmall,
                color = EdgeMeshColors.PrecisionAmber,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Run full on-device LiteRT INT8 inspection, WebP ROI cropping, and SQLite outbox queuing without a cloud server.",
                style = MaterialTheme.typography.bodySmall,
                color = EdgeMeshColors.TextSecondary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = viewModel::continueInOfflineFieldMode,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = EdgeMeshColors.PrecisionAmber,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
            ) {
                Text(
                    text = "Continue in Offline Field Mode",
                    style = EdgeMeshMonoStyles.HudReadout.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

@Composable
private fun AuthModeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (selected) {
                    EdgeMeshColors.ElectricEmerald.copy(alpha = 0.16f)
                } else {
                    EdgeMeshColors.ObsidianBg.copy(alpha = 0.55f)
                },
            )
            .border(
                1.dp,
                if (selected) EdgeMeshColors.ElectricEmerald else EdgeMeshColors.HairlineBorder,
                RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = EdgeMeshMonoStyles.HudReadout,
            color = if (selected) EdgeMeshColors.ElectricEmerald else EdgeMeshColors.TextSecondary,
        )
    }
}

@Composable
private fun AuthTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isPassword: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
            )
        },
        visualTransformation = if (isPassword) {
            PasswordVisualTransformation()
        } else {
            androidx.compose.ui.text.input.VisualTransformation.None
        },
        textStyle = EdgeMeshMonoStyles.HashOrKey.copy(color = EdgeMeshColors.TextPrimary),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = EdgeMeshColors.ElectricEmerald,
            unfocusedBorderColor = EdgeMeshColors.HairlineBorder,
            focusedLabelColor = EdgeMeshColors.ElectricEmerald,
            unfocusedLabelColor = EdgeMeshColors.TextSecondary,
            cursorColor = EdgeMeshColors.ElectricEmerald,
            focusedContainerColor = EdgeMeshColors.ObsidianBg.copy(alpha = 0.6f),
            unfocusedContainerColor = EdgeMeshColors.ObsidianBg.copy(alpha = 0.6f),
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
