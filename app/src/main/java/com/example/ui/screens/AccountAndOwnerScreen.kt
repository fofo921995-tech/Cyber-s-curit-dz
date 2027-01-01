package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.OwnerAuthState
import com.example.model.UserAccount
import com.example.ui.components.formatAuditTimestamp
import com.example.ui.theme.WebGuardColors

@Composable
fun AccountAndOwnerScreen(
    googleEmail: String,
    isAdminAccess: Boolean,
    isAdminConsoleActive: Boolean,
    activeUser: UserAccount?,
    ownerAuthState: OwnerAuthState,
    filteredUsers: List<UserAccount>,
    totalUsersCount: Int,
    totalScansCount: Int,
    ownerSearchQuery: String,
    isBusy: Boolean,
    errorMessage: String?,
    feedbackMessage: String?,
    onClearError: () -> Unit,
    onClearFeedback: () -> Unit,
    onUpdateProfile: (
        fullName: String,
        email: String,
        phone: String,
        organization: String,
        city: String,
        websiteUrl: String
    ) -> Unit,
    onLogoutUser: () -> Unit,
    onReturnToOnboarding: () -> Unit,
    onUnlockCloudAdmin: () -> Unit,
    onSetupOwner: (username: String, password: String, confirmPassword: String) -> Unit,
    onLoginOwner: (username: String, password: String) -> Unit,
    onUpdateOwnerPassword: (current: String, next: String, confirm: String) -> Unit,
    onLogoutOwner: () -> Unit,
    onOwnerSearchChange: (String) -> Unit,
    onDeleteUser: (Long) -> Unit,
    onBuildExportText: () -> String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var userPendingDelete by remember { mutableStateOf<UserAccount?>(null) }

    if (showEditProfileDialog && activeUser != null) {
        EditUserProfileDialog(
            user = activeUser,
            onDismiss = { showEditProfileDialog = false },
            onSave = { name, mail, phone, org, city, site ->
                onUpdateProfile(name, mail, phone, org, city, site)
                showEditProfileDialog = false
            }
        )
    }

    if (showChangePasswordDialog) {
        ChangeOwnerPasswordDialog(
            onDismiss = { showChangePasswordDialog = false },
            onSave = { current, next, confirm ->
                onUpdateOwnerPassword(current, next, confirm)
                showChangePasswordDialog = false
            }
        )
    }

    userPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { userPendingDelete = null },
            title = { Text("Supprimer cet utilisateur ?") },
            text = {
                Text("Les coordonnées de ${target.fullName} (${target.email}) seront supprimées de Cloud Firestore.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteUser(target.id)
                        userPendingDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_user_button")
                ) {
                    Text("Supprimer")
                }
            },
            dismissButton = {
                TextButton(onClick = { userPendingDelete = null }) {
                    Text("Annuler")
                }
            }
        )
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (isAdminAccess) "Compte & Console Admin" else "Compte & Propriétaire",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (isAdminAccess) {
                            "Accès Administrateur Cloud activé : gérez votre profil et l'annuaire global."
                        } else {
                            "Gérez vos coordonnées utilisateur et le verrouillage propriétaire."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                AnimatedVisibility(visible = feedbackMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = WebGuardColors.semantic.successContainer,
                        border = BorderStroke(1.dp, WebGuardColors.semantic.success.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = WebGuardColors.semantic.success,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = feedbackMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = WebGuardColors.semantic.onSuccessContainer
                                )
                            }
                            IconButton(onClick = onClearFeedback) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = "Fermer le message",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                AnimatedVisibility(visible = errorMessage != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onClearError) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = "Effacer l'erreur",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (activeUser != null) {
                item {
                    ActiveUserProfileCard(
                        googleEmail = googleEmail,
                        user = activeUser,
                        onEdit = { showEditProfileDialog = true },
                        onLogout = onLogoutUser
                    )
                }
            } else {
                item {
                    AdminSessionGoogleCard(
                        googleEmail = googleEmail,
                        onCompleteProfile = onReturnToOnboarding,
                        onLogoutGoogle = onLogoutUser
                    )
                }
            }

            if (!isAdminConsoleActive) {
                if (isAdminAccess) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.AdminPanelSettings,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(26.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "Accès Administrateur Cloud",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Compte Google autorisé : $googleEmail",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Button(
                                    onClick = onUnlockCloudAdmin,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("unlock_cloud_admin_button")
                                ) {
                                    Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Ouvrir la console Admin")
                                }
                            }
                        }
                    }
                }
                item {
                    OwnerAuthCard(
                        ownerAuthState = ownerAuthState,
                        isBusy = isBusy,
                        onClearError = onClearError,
                        onSetupOwner = onSetupOwner,
                        onLoginOwner = onLoginOwner
                    )
                }
            } else {
                val adminDisplayLabel = when {
                    ownerAuthState is OwnerAuthState.Unlocked -> ownerAuthState.username
                    isAdminAccess && googleEmail.isNotBlank() -> "$googleEmail (Admin Cloud)"
                    else -> "Administrateur"
                }
                item {
                    OwnerDashboardHeaderCard(
                        ownerUsername = adminDisplayLabel,
                        isCloudAdmin = isAdminAccess,
                        canChangePassword = ownerAuthState is OwnerAuthState.Unlocked,
                        totalUsersCount = totalUsersCount,
                        totalScansCount = totalScansCount,
                        onChangePassword = { showChangePasswordDialog = true },
                        onExportUsers = {
                            val exportIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Annuaire utilisateurs 213 WebGuard")
                                putExtra(Intent.EXTRA_TEXT, onBuildExportText())
                            }
                            context.startActivity(
                                Intent.createChooser(exportIntent, "Exporter les utilisateurs")
                            )
                        },
                        onLogoutOwner = onLogoutOwner
                    )
                }

                if (!isAdminAccess) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = WebGuardColors.semantic.infoContainer.copy(alpha = 0.78f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
                        ) {
                            Text(
                                text = "Console Admin locale active ($adminDisplayLabel). Pour lister tous les comptes dans Cloud Firestore, connectez-vous également avec le compte Google administrateur autorisé.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = ownerSearchQuery,
                        onValueChange = onOwnerSearchChange,
                        singleLine = true,
                        label = { Text("Rechercher un utilisateur") },
                        placeholder = { Text("Nom, e-mail, téléphone, ville…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (ownerSearchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onOwnerSearchChange("") },
                                    modifier = Modifier.testTag("clear_owner_search_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Clear,
                                        contentDescription = "Effacer la recherche",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("owner_user_search_input")
                    )
                }

                if (filteredUsers.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = if (totalUsersCount == 0) {
                                    "Aucun profil enregistré accessible pour cet e-mail."
                                } else {
                                    "Aucun utilisateur ne correspond à « $ownerSearchQuery »."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(18.dp)
                            )
                        }
                    }
                } else {
                    items(filteredUsers, key = { it.id }) { user ->
                        OwnerDirectoryUserCard(
                            user = user,
                            onCopy = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val summary = buildString {
                                    appendLine(user.fullName)
                                    appendLine("E-mail : ${user.email}")
                                    appendLine("Téléphone : ${user.phone}")
                                    appendLine("Ville : ${user.city}")
                                    if (user.organization.isNotBlank()) appendLine("Organisation : ${user.organization}")
                                    if (user.websiteUrl.isNotBlank()) appendLine("Site web : ${user.websiteUrl}")
                                }
                                clipboard.setPrimaryClip(ClipData.newPlainText("Coordonnées utilisateur", summary))
                            },
                            onDelete = { userPendingDelete = user }
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ActiveUserProfileCard(
    googleEmail: String,
    user: UserAccount,
    onEdit: () -> Unit,
    onLogout: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = user.fullName,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (googleEmail.isNotBlank()) {
                                "Cloud Google : $googleEmail"
                            } else {
                                "Inscrit le ${formatAuditTimestamp(user.registeredAtMs)}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("edit_profile_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Modifier mes coordonnées",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            CoordinateRow(icon = Icons.Rounded.Email, label = "E-mail", value = user.email)
            CoordinateRow(icon = Icons.Rounded.Phone, label = "Téléphone", value = user.phone)
            CoordinateRow(icon = Icons.Rounded.LocationCity, label = "Ville / Wilaya", value = user.city)
            if (user.organization.isNotBlank()) {
                CoordinateRow(icon = Icons.Rounded.Business, label = "Organisation", value = user.organization)
            }
            if (user.websiteUrl.isNotBlank()) {
                CoordinateRow(icon = Icons.Rounded.Language, label = "Site web", value = user.websiteUrl)
            }

            OutlinedButton(
                onClick = onLogout,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("logout_user_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Se déconnecter du compte Google")
            }
        }
    }
}

@Composable
private fun AdminSessionGoogleCard(
    googleEmail: String,
    onCompleteProfile: () -> Unit,
    onLogoutGoogle: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Session Google : ${googleEmail.ifBlank { "Connecté" }}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Vous êtes connecté en mode Administrateur sans profil utilisateur dédié.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCompleteProfile,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("complete_profile_from_admin_button")
                ) {
                    Text("Créer profil")
                }
                OutlinedButton(
                    onClick = onLogoutGoogle,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("logout_google_from_admin_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Déconnexion")
                }
            }
        }
    }
}

@Composable
private fun OwnerDashboardHeaderCard(
    ownerUsername: String,
    isCloudAdmin: Boolean,
    canChangePassword: Boolean,
    totalUsersCount: Int,
    totalScansCount: Int,
    onChangePassword: () -> Unit,
    onExportUsers: () -> Unit,
    onLogoutOwner: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AdminPanelSettings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (isCloudAdmin) "Console Administrateur" else "Espace Propriétaire",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Connecté : $ownerUsername",
                            style = MaterialTheme.typography.bodySmall,
                            color = WebGuardColors.semantic.success,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onLogoutOwner,
                    modifier = Modifier.testTag("logout_owner_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Verrouiller l'espace propriétaire",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricPill(
                    title = "Utilisateurs inscrits",
                    value = totalUsersCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    title = "Audits enregistrés",
                    value = totalScansCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (canChangePassword) {
                    OutlinedButton(
                        onClick = onChangePassword,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("change_owner_password_button")
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Mot de passe")
                    }
                }
                Button(
                    onClick = onExportUsers,
                    enabled = totalUsersCount > 0,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_users_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Exporter l'annuaire")
                }
            }
        }
    }
}

@Composable
private fun MetricPill(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun OwnerDirectoryUserCard(
    user: UserAccount,
    onCopy: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("owner_user_card_${user.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = user.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Inscrit le ${formatAuditTimestamp(user.registeredAtMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.testTag("copy_user_${user.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copier les coordonnées",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_user_${user.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Supprimer l'utilisateur",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            CoordinateRow(icon = Icons.Rounded.Email, label = "E-mail", value = user.email)
            CoordinateRow(icon = Icons.Rounded.Phone, label = "Téléphone", value = user.phone)
            CoordinateRow(icon = Icons.Rounded.LocationCity, label = "Ville", value = user.city)
            if (user.organization.isNotBlank()) {
                CoordinateRow(icon = Icons.Rounded.Business, label = "Organisation", value = user.organization)
            }
            if (user.websiteUrl.isNotBlank()) {
                CoordinateRow(icon = Icons.Rounded.Language, label = "Site web", value = user.websiteUrl)
            }
        }
    }
}

@Composable
private fun CoordinateRow(
    icon: ImageVector,
    label: String,
    value: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = "$label :",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EditUserProfileDialog(
    user: UserAccount,
    onDismiss: () -> Unit,
    onSave: (
        fullName: String,
        email: String,
        phone: String,
        organization: String,
        city: String,
        websiteUrl: String
    ) -> Unit
) {
    var fullName by rememberSaveable(user.id) { mutableStateOf(user.fullName) }
    var email by rememberSaveable(user.id) { mutableStateOf(user.email) }
    var phone by rememberSaveable(user.id) { mutableStateOf(user.phone) }
    var organization by rememberSaveable(user.id) { mutableStateOf(user.organization) }
    var city by rememberSaveable(user.id) { mutableStateOf(user.city) }
    var websiteUrl by rememberSaveable(user.id) { mutableStateOf(user.websiteUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Modifier mes coordonnées") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    singleLine = true,
                    label = { Text("Nom complet") }
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    label = { Text("E-mail") }
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    label = { Text("Téléphone") }
                )
                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it },
                    singleLine = true,
                    label = { Text("Ville / Wilaya") }
                )
                OutlinedTextField(
                    value = organization,
                    onValueChange = { organization = it },
                    singleLine = true,
                    label = { Text("Organisation") }
                )
                OutlinedTextField(
                    value = websiteUrl,
                    onValueChange = { websiteUrl = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    label = { Text("Site web principal") }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(fullName, email, phone, organization, city, websiteUrl) },
                modifier = Modifier.testTag("save_profile_edit_button")
            ) {
                Text("Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuler")
            }
        }
    )
}

@Composable
private fun ChangeOwnerPasswordDialog(
    onDismiss: () -> Unit,
    onSave: (current: String, next: String, confirm: String) -> Unit
) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Changer le mot de passe") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text("Mot de passe actuel") }
                )
                OutlinedTextField(
                    value = next,
                    onValueChange = { next = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text("Nouveau mot de passe") }
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text("Confirmer le nouveau") }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(current, next, confirm) },
                modifier = Modifier.testTag("save_owner_password_button")
            ) {
                Text("Valider")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuler")
            }
        }
    )
}
