package com.cfpanel.android.feature.accounts

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cfpanel.android.R
import com.cfpanel.android.core.designsystem.components.LocalPrivacyMaskEnabled
import com.cfpanel.android.core.designsystem.components.maskAccountName
import com.cfpanel.android.core.model.CloudflareAccount

@Composable
fun AccountFilterStrip(
    accounts: List<CloudflareAccount>,
    selectedAccountId: String?,
    includeAllOption: Boolean,
    onSelectAccount: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (accounts.isEmpty()) return

    val privacyMasked = LocalPrivacyMaskEnabled.current
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (includeAllOption) {
            FilterChip(
                selected = selectedAccountId == null,
                onClick = { onSelectAccount(null) },
                label = { Text(stringResource(R.string.filter_all_accounts)) },
            )
        }
        accounts.forEach { account ->
            FilterChip(
                selected = selectedAccountId == account.id,
                onClick = { onSelectAccount(account.id) },
                label = { Text(maskAccountName(account.name, privacyMasked)) },
            )
        }
    }
}
