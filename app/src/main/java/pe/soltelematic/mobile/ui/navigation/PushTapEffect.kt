package pe.soltelematic.mobile.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavHostController
import kotlinx.coroutines.flow.first
import org.koin.compose.koinInject
import pe.soltelematic.mobile.core.navigation.EventMapOpenRequest
import pe.soltelematic.mobile.core.navigation.EventMapRequestBus
import pe.soltelematic.mobile.core.navigation.PushTapBus
import pe.soltelematic.mobile.core.push.PushTap
import pe.soltelematic.mobile.domain.repository.AssetRepository

/**
 * Abre la notificación pendiente cuando [ready] (ya fuera del login). Debajo queda solo el Mapa,
 * para que "atrás" vuelva a la pantalla principal.
 */
@Composable
fun PushTapEffect(
    navController: NavHostController,
    ready: Boolean,
    pushTapBus: PushTapBus = koinInject(),
    eventMapRequestBus: EventMapRequestBus = koinInject(),
    assetRepository: AssetRepository = koinInject()
) {
    val pending by pushTapBus.pending.collectAsState()

    LaunchedEffect(pending, ready) {
        val tap = pending ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect

        val route = when (tap) {
            PushTap.OpenAlerts -> Destination.Events.route
            is PushTap.OpenEvent -> {
                // Antes de clear(): cambiar la clave del efecto cancelaría esta lectura.
                val unitName = assetRepository.observeAssets().first()
                    .firstOrNull { it.id == tap.event.deviceId }?.name
                val event = tap.event.copy(deviceName = unitName ?: tap.event.deviceName)
                eventMapRequestBus.requestOpen(
                    EventMapOpenRequest(event, hasResolvedAddress = false, resolvedAddress = null)
                )
                Destination.EventMap.createRoute(event.id)
            }
        }
        pushTapBus.clear()
        navController.navigate(route) {
            popUpTo(Destination.Map.route)
            launchSingleTop = true
        }
    }
}
