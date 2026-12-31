package pe.soltelematic.mobile.core.push

import pe.soltelematic.mobile.core.navigation.EventMapRequestBus
import pe.soltelematic.mobile.core.navigation.PushTapBus
import pe.soltelematic.mobile.core.session.AlertsCleanup

/**
 * [cancelNotifications] es NotificationManagerCompat.cancelAll(): la app solo publica alertas, y así
 * caen también las que dibuja el sistema (van a nombre de la app, con ids que no conocemos).
 */
class PushAlertsCleanup(
    private val cancelNotifications: () -> Unit,
    private val pushTapBus: PushTapBus,
    private val eventMapRequestBus: EventMapRequestBus
) : AlertsCleanup {
    override fun clear() {
        cancelNotifications()
        pushTapBus.clear()
        eventMapRequestBus.clear()
    }
}
