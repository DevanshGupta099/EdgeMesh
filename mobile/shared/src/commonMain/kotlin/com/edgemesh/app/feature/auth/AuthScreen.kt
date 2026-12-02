package com.edgemesh.app.feature.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edgemesh.app.core.designsystem.EdgeMeshColors
import com.edgemesh.app.core.designsystem.EdgeMeshLogoMark
import com.edgemesh.app.core.designsystem.EdgeMeshMonoStyles
import com.edgemesh.app.core.designsystem.StudioSegmentedControl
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
            .background(EdgeMeshColors.PureCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            // Minimal geometric EdgeMesh header
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                EdgeMeshLogoMark()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "EdgeMesh",
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = EdgeMeshColors.TextPrimary,
                    )
                    Text(
                        text = "On-device visual intelligence & fleet MLOps",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EdgeMeshColors.TextSecondary,
                    )
                }
            }

            // Mode switch: Sign in | Create account
            StudioSegmentedControl(
                options = listOf("Sign in", "Create account"),
                selectedIndex = if (state.isCreateAccountMode) 1 else 0,
                onSelect = { idx ->
                    val wantCreate = idx == 1
                    if (wantCreate != state.isCreateAccountMode) {
                        viewModel.toggleCreateAccountMode()
                    }
                },
            )

            // Understated filled inputs
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StudioTextField(
                    value = state.email,
                    onValueChange = viewModel::onEmailChange,
                    placeholder = "Operator email",
                )
                StudioTextField(
                    value = state.password,
                    onValueChange = viewModel::onPasswordChange,
                    placeholder = "Password (min 6 chars)",
                    isPassword = true,
                )
                StudioTextField(
                    value = state.orgId,
                    onValueChange = viewModel::onOrgIdChange,
                    placeholder = "Organization code",
                )
                StudioTextField(
                    value = state.gatewayUrl,
                    onValueChange = viewModel::onGatewayUrlChange,
                    placeholder = "Gateway URL (optional)",
                )
                StudioTextField(
                    value = state.bearerToken,
                    onValueChange = viewModel::onBearerTokenChange,
                    placeholder = "OIDC / JWT Bearer Token (optional for Live)",
                    isPassword = true,
                )
            }

            // Compact Role Segmented Control
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Operator role",
                    style = MaterialTheme.typography.labelMedium,
                    color = EdgeMeshColors.TextSecondary,
                )
                val roleLabels = listOf("Inspector", "ML Eng", "Admin")
                val roleValues = listOf(UserRole.INSPECTOR, UserRole.ML_ENGINEER, UserRole.ORG_ADMIN)
                val selectedRoleIndex = roleValues.indexOf(state.selectedRole).coerceAtLeast(0)
                StudioSegmentedControl(
                    options = roleLabels,
                    selectedIndex = selectedRoleIndex,
                    onSelect = { idx -> viewModel.onSelectRole(roleValues[idx]) },
                )
            }

            state.errorMessage?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = EdgeMeshColors.StatusCritical,
                )
            }

            // Primary Studio White CTA + Subtle Secondary Offline Button
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = viewModel::submitCredentials,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EdgeMeshColors.StudioWhite,
                        contentColor = EdgeMeshColors.PureCanvas,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    Text(
                        text = if (state.isCreateAccountMode) "Create account" else "Sign in",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }

                OutlinedButton(
                    onClick = viewModel::continueInOfflineFieldMode,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.75.dp, EdgeMeshColors.HairlineStroke),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = EdgeMeshColors.SecondaryButtonBg,
                        contentColor = EdgeMeshColors.TextPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Text(
                        text = "Continue in Offline Mode",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Node · ${state.deviceId}",
            style = EdgeMeshMonoStyles.HashOrKey,
            color = EdgeMeshColors.TextMuted,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun StudioTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        placeholder = {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium,
                color = EdgeMeshColors.TextMuted,
            )
        },
        visualTransformation = if (isPassword) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        shape = RoundedCornerShape(12.dp),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = EdgeMeshColors.TextPrimary),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = EdgeMeshColors.StudioWhite,
            unfocusedBorderColor = EdgeMeshColors.HairlineStroke,
            focusedContainerColor = EdgeMeshColors.CardSurface,
            unfocusedContainerColor = EdgeMeshColors.CardSurface,
            cursorColor = EdgeMeshColors.StudioWhite,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
