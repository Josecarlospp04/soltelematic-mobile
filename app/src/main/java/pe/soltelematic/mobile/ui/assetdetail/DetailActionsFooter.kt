package pe.soltelematic.mobile.ui.assetdetail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.Button
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import pe.soltelematic.mobile.R
import pe.soltelematic.mobile.domain.model.DeviceCommand
import pe.soltelematic.mobile.domain.model.summary
import pe.soltelematic.mobile.domain.model.engineCutWarning
import pe.soltelematic.mobile.domain.model.cutsEngine
import pe.soltelematic.mobile.domain.model.EngineCutWarning
import pe.soltelematic.mobile.domain.model.EngineCutRequest
import pe.soltelematic.mobile.domain.model.Asset
import pe.soltelematic.mobile.ui.theme.LocalSoltelematicColors
import pe.soltelematic.mobile.ui.theme.SoltelematicIconSpec
import pe.soltelematic.mobile.ui.theme.SoltelematicMinTouchTarget
import pe.soltelematic.mobile.ui.theme.SoltelematicShapes
import pe.soltelematic.mobile.ui.theme.SoltelematicSpacing

/**
 * Compartir abre ShareLinkSheet (elegir duración -> generar -> copiar/compartir el enlace público
 * de ubicación en vivo, ver SharingRepository). El sheet se abre/cierra con estado LOCAL de este
 * Composable (isShareSheetOpen), igual que formCommand/pendingCommand en CommandsSection -- lo que
 * pasa DENTRO del sheet (duración elegida, carga, enlace, error) sí vive en el ViewModel, porque
 * implica una llamada de red (ver AssetDetailUiState.ShareLinkState, mismo criterio que
 * sendingCommandType). Historial ya navega a ui/history/HistoryScreen (Sprint 2B). Comandos ya no
 * es un gate -- ver CommandsSection.
 *
 * Este footer vive en el bottomBar del Scaffold de AssetDetailScreen -- Scaffold NO le agrega
 * ningún inset por su cuenta cuando hay topBar/bottomBar (da por hecho que cada uno se encarga del
 * suyo, ver doc de Scaffold), así que, igual que AppBottomBar (NavigationBar de Material3, ya
 * resuelve esto solo) y que los overlays de MapScreen.kt (Bloque de rediseño del mapa, mismo
 * criterio con windowInsetsPadding + WindowInsets.safeDrawing.only), este Composable se encarga de
 * su propio inset inferior en vez de asumir que alguien más lo hace. El background surface va
 * ANTES del windowInsetsPadding a propósito: pinta hasta el borde real de la pantalla (incluida la
 * franja bajo la barra del sistema), mientras el padding empuja el contenido lejos de ella --
 * sin esto la barra del sistema (transparente en edge-to-edge, ver MainActivity) se ve flotando
 * sobre el contenido en vez de sobre un fondo sólido.
 */
@Composable
fun DetailActionsFooter(
    onOpenHistory: () -> Unit,
    commands: List<DeviceCommand>,
    isCommandsLoading: Boolean,
    sendingCommandType: String?,
    liveAsset: Asset?,
    onSendCommand: (type: String, attributes: Map<String, String>) -> Unit,
    shareLinkState: ShareLinkState,
    onShareDurationSelected: (ShareDurationOption) -> Unit,
    onGenerateShareLink: () -> Unit,
    onShareSheetDismissed: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isShareSheetOpen by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(SoltelematicSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(SoltelematicSpacing.md)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(SoltelematicSpacing.sm), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onOpenHistory,
                shape = SoltelematicShapes.small,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = SoltelematicMinTouchTarget)
            ) {
                Text(stringResource(R.string.asset_detail_action_history), style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = { isShareSheetOpen = true },
                shape = SoltelematicShapes.small,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = SoltelematicMinTouchTarget)
            ) {
                Text(stringResource(R.string.asset_detail_action_share), style = MaterialTheme.typography.labelLarge)
            }
        }
        CommandsSection(
            commands = commands,
            isLoading = isCommandsLoading,
            sendingCommandType = sendingCommandType,
            liveAsset = liveAsset,
            onSendCommand = onSendCommand
        )
    }

    if (isShareSheetOpen) {
        ShareLinkSheet(
            state = shareLinkState,
            onDurationSelected = onShareDurationSelected,
            onGenerateClick = onGenerateShareLink,
            onDismiss = {
                isShareSheetOpen = false
                onShareSheetDismissed()
            }
        )
    }
}

/**
 * Lista de comandos disponibles (GET commands, ya resuelta por el ViewModel -- el servidor decide
 * qué mostrar según permisos, acá no se filtra nada). Un tap dispara, según DeviceCommand:
 * - canSendDirectly (sin atributos, o todos con default y ninguno obligatorio): confirmación simple
 *   (o de advertencia si isRawCommand, ver RawCommandWarningDialog) y se envía.
 * - si no, abre CommandFormSheet; su botón "Enviar" es la confirmación para comandos guardados o
 *   de protocolo, y para isRawCommand pasa antes por la misma advertencia de arriba.
 * - un apagado de motor (DeviceCommand.cutsEngine, sobre lo que de verdad se va a enviar), venga
 *   directo o del formulario, pasa en cambio por EngineCutDialog: dos confirmaciones seguidas y el
 *   aviso de movimiento/sin reporte, sin impedir nunca el envío (port de iOS, EngineCutSheet).
 *
 * Colapsable, y SIEMPRE arranca colapsada (remember, no rememberSaveable -- ver
 * CollapsibleCommandsHeader): antes la lista completa quedaba expandida por defecto y empujaba el
 * resto de la ficha, incluso con 10+ comandos. Sin comandos (ya resuelto, no cargando) la sección
 * entera no se dibuja -- un encabezado colapsable que solo lleva a "no hay nada acá" no aporta,
 * ocupa menos que el mensaje de vacío que mostraba antes.
 */
@Composable
private fun CommandsSection(
    commands: List<DeviceCommand>,
    isLoading: Boolean,
    sendingCommandType: String?,
    liveAsset: Asset?,
    onSendCommand: (type: String, attributes: Map<String, String>) -> Unit
) {
    var pendingCommand by remember { mutableStateOf<DeviceCommand?>(null) }
    var engineCut by remember { mutableStateOf<EngineCutRequest?>(null) }
    var formCommand by remember { mutableStateOf<DeviceCommand?>(null) }
    var rawConfirm by remember { mutableStateOf<Pair<DeviceCommand, Map<String, String>>?>(null) }
    val isSendingAny = sendingCommandType != null

    when {
        isLoading -> CommandsLoadingSection()
        commands.isNotEmpty() -> CollapsibleCommandsHeader(
            commands = commands,
            sendingCommandType = sendingCommandType,
            isSendingAny = isSendingAny,
            onCommandClick = { command ->
                when {
                    !command.canSendDirectly -> formCommand = command
                    command.cutsEngine(command.directValues()) -> engineCut = EngineCutRequest(command, command.directValues())
                    else -> pendingCommand = command
                }
            }
        )
        // commands.isEmpty() && !isLoading: nada que dibujar, ver doc comment arriba.
    }

    pendingCommand?.let { command ->
        val isSending = sendingCommandType == command.type
        DismissCommandDialogWhenDone(type = command.type, sendingCommandType = sendingCommandType) { pendingCommand = null }
        val directAttributes = remember(command) { command.directValues() }
        if (command.isRawCommand) {
            RawCommandWarningDialog(
                title = command.title,
                isSending = isSending,
                onConfirm = { onSendCommand(command.type, directAttributes) },
                onDismiss = { pendingCommand = null }
            )
        } else {
            SimpleCommandConfirmDialog(
                title = command.title,
                isSending = isSending,
                onConfirm = { onSendCommand(command.type, directAttributes) },
                onDismiss = { pendingCommand = null }
            )
        }
    }

    formCommand?.let { command ->
        val isSending = sendingCommandType == command.type
        DismissCommandDialogWhenDone(type = command.type, sendingCommandType = sendingCommandType) { formCommand = null }
        CommandFormSheet(
            command = command,
            isSending = isSending,
            onDismiss = { formCommand = null },
            onSubmit = { values ->
                if (command.cutsEngine(values)) {
                    // Lo escrito en el formulario puede ser un corte (p. ej. "setdigout 1" en texto
                    // libre): va a la doble confirmación, también si es un comando personalizado.
                    formCommand = null
                    engineCut = EngineCutRequest(command, values)
                } else if (command.isRawCommand) {
                    formCommand = null
                    rawConfirm = command to values
                } else {
                    onSendCommand(command.type, values)
                }
            }
        )
    }

    engineCut?.let { request ->
        val isSending = sendingCommandType == request.command.type
        DismissCommandDialogWhenDone(type = request.command.type, sendingCommandType = sendingCommandType) { engineCut = null }
        EngineCutDialog(
            request = request,
            unitName = liveAsset?.name ?: stringResource(R.string.asset_unnamed),
            warning = engineCutWarning(liveAsset),
            isSending = isSending,
            onAccept = { engineCut = request.accept() },
            onConfirm = { request.valuesToSend()?.let { values -> onSendCommand(request.command.type, values) } },
            onDismiss = { engineCut = null }
        )
    }

    rawConfirm?.let { (command, values) ->
        val isSending = sendingCommandType == command.type
        DismissCommandDialogWhenDone(type = command.type, sendingCommandType = sendingCommandType) { rawConfirm = null }
        RawCommandWarningDialog(
            title = command.title,
            isSending = isSending,
            onConfirm = { onSendCommand(command.type, values) },
            onDismiss = { rawConfirm = null }
        )
    }
}

/**
 * Cierra un diálogo/sheet de comando solo. DESPUÉS de que un envío que arrancó con él haya
 * terminado -- hasSent evita que se dispare apenas se abre (sendingCommandType ya es null en ese
 * momento, antes de que el usuario confirme nada).
 */
@Composable
private fun DismissCommandDialogWhenDone(type: String, sendingCommandType: String?, onDismiss: () -> Unit) {
    var hasSent by remember(type) { mutableStateOf(false) }
    val isSending = sendingCommandType == type
    LaunchedEffect(isSending) {
        if (isSending) hasSent = true
        if (hasSent && !isSending) onDismiss()
    }
}

@Composable
private fun CommandsLoadingSection() {
    Column(verticalArrangement = Arrangement.spacedBy(SoltelematicSpacing.sm)) {
        Text(
            text = stringResource(R.string.asset_detail_action_commands).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SoltelematicSpacing.sm),
            modifier = Modifier.heightIn(min = SoltelematicMinTouchTarget)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(SoltelematicIconSpec.small),
                strokeWidth = SoltelematicIconSpec.strokeWidth
            )
            Text(
                text = stringResource(R.string.asset_detail_commands_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalSoltelematicColors.current.inkFaint
            )
        }
    }
}

/**
 * Encabezado tocable (título + contador + chevron que rota) que expande/colapsa la lista completa
 * debajo -- remember (no rememberSaveable): cada apertura de la ficha es una composición nueva de
 * AssetDetailScreen, así que arranca colapsada siempre, sin recordar el estado de una visita
 * anterior. AnimatedVisibility anima la aparición/desaparición de la lista (mismo patrón que
 * ExtraStatsSection en HistoryTimeline.kt) en vez de un salto brusco.
 */
@Composable
private fun CollapsibleCommandsHeader(
    commands: List<DeviceCommand>,
    sendingCommandType: String?,
    isSendingAny: Boolean,
    onCommandClick: (DeviceCommand) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(targetValue = if (expanded) 180f else 0f, label = "commandsChevron")

    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SoltelematicMinTouchTarget)
                .clickable { expanded = !expanded }
        ) {
            Text(
                text = stringResource(R.string.asset_detail_action_commands).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(R.string.asset_detail_commands_count, commands.size),
                style = MaterialTheme.typography.labelSmall,
                color = LocalSoltelematicColors.current.inkFaint,
                modifier = Modifier.padding(start = SoltelematicSpacing.xs)
            )
            Spacer(modifier = Modifier.weight(1f))
            Icon(
                Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = LocalSoltelematicColors.current.inkFaint,
                modifier = Modifier
                    .size(SoltelematicIconSpec.small)
                    .rotate(chevronRotation)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column {
                commands.forEach { command ->
                    CommandRow(
                        command = command,
                        isSending = sendingCommandType == command.type,
                        enabled = !isSendingAny,
                        onClick = { onCommandClick(command) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CommandRow(command: DeviceCommand, isSending: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SoltelematicMinTouchTarget)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Text(
            text = command.title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else LocalSoltelematicColors.current.inkFaint,
            modifier = Modifier.weight(1f)
        )
        if (isSending) {
            CircularProgressIndicator(
                modifier = Modifier.size(SoltelematicIconSpec.small),
                strokeWidth = SoltelematicIconSpec.strokeWidth
            )
        } else {
            // Send: se puede disparar con una sola confirmación. ChevronRight: abre un formulario antes.
            Icon(
                imageVector = if (command.canSendDirectly) Icons.AutoMirrored.Filled.Send else Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = LocalSoltelematicColors.current.inkFaint,
                modifier = Modifier.size(SoltelematicIconSpec.small)
            )
        }
    }
}

@Composable
private fun SimpleCommandConfirmDialog(title: String, isSending: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!isSending) onDismiss() },
        title = { Text(stringResource(R.string.asset_detail_command_confirm_title)) },
        text = { Text(stringResource(R.string.asset_detail_command_confirm_message, title)) },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !isSending) {
                if (isSending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(SoltelematicIconSpec.small),
                        strokeWidth = SoltelematicIconSpec.strokeWidth
                    )
                } else {
                    Text(stringResource(R.string.asset_detail_command_send))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSending) { Text(stringResource(R.string.asset_detail_command_cancel)) }
        }
    )
}

/** Solo para DeviceCommand.isRawCommand ("custom"/"serial"): el usuario escribió un texto libre que va directo al dispositivo. */
@Composable
private fun RawCommandWarningDialog(title: String, isSending: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!isSending) onDismiss() },
        icon = { Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.asset_detail_command_raw_warning_title)) },
        text = { Text(stringResource(R.string.asset_detail_command_raw_warning_message, title)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !isSending,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                if (isSending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(SoltelematicIconSpec.small),
                        strokeWidth = SoltelematicIconSpec.strokeWidth,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text(stringResource(R.string.asset_detail_command_send))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSending) { Text(stringResource(R.string.asset_detail_command_cancel)) }
        }
    )
}

/** Valores con los que se envía un comando sin formulario (DeviceCommand.canSendDirectly). */
private fun DeviceCommand.directValues(): Map<String, String> = attributes.associate { it.name to it.defaultValue.orEmpty() }

/**
 * Doble confirmación del apagado de motor (port de iOS, EngineCutSheet). El nombre de la unidad se ve
 * en los dos pasos, y el aviso (en rojo) se actualiza si la unidad arranca o se detiene con el diálogo
 * abierto (liveAsset viene del sondeo de 7 s). El aviso SOLO informa: el botón de enviar nunca se
 * deshabilita por él (en caso de robo hay que poder cortar el motor aunque la unidad se mueva).
 *
 * Al pasar al segundo paso, "Cancelar" queda donde estaba "Continuar" (a la derecha): un doble toque
 * no envía. Por eso en el segundo paso el slot confirmButton de AlertDialog lleva Cancelar.
 */
@Composable
private fun EngineCutDialog(
    request: EngineCutRequest,
    unitName: String,
    warning: EngineCutWarning?,
    isSending: Boolean,
    onAccept: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val isSecondStep = request.accepted
    val cancelButton: @Composable () -> Unit = {
        TextButton(onClick = onDismiss, enabled = !isSending) { Text(stringResource(R.string.asset_detail_command_cancel)) }
    }
    AlertDialog(
        onDismissRequest = { if (!isSending) onDismiss() },
        icon = { Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = {
            Text(
                if (isSecondStep) stringResource(R.string.engine_cut_second_title)
                else stringResource(R.string.engine_cut_first_title, unitName)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(SoltelematicSpacing.md)) {
                Text(
                    if (isSecondStep) stringResource(R.string.engine_cut_second_message, unitName)
                    else stringResource(R.string.engine_cut_first_message, request.command.summary(request.values))
                )
                warning?.let { EngineCutWarningBanner(it) }
            }
        },
        confirmButton = {
            if (isSecondStep) {
                cancelButton()
            } else {
                TextButton(onClick = onAccept) { Text(stringResource(R.string.engine_cut_continue)) }
            }
        },
        dismissButton = {
            if (isSecondStep) {
                Button(
                    onClick = onConfirm,
                    enabled = !isSending,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    if (isSending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(SoltelematicIconSpec.small),
                            strokeWidth = SoltelematicIconSpec.strokeWidth,
                            color = MaterialTheme.colorScheme.onError
                        )
                    } else {
                        Text(stringResource(R.string.engine_cut_confirm))
                    }
                }
            } else {
                cancelButton()
            }
        }
    )
}

/**
 * Aviso en rojo sobre el fondo de error del tema. El rojo del tema sobre ese fondo da 3,9:1 en claro
 * y 4,1:1 en oscuro: se oscurece/aclara un 10 % para pasar de 4,5:1 (4,67 y 4,63), como hace iOS con
 * su rojo de aviso.
 */
@Composable
private fun EngineCutWarningBanner(warning: EngineCutWarning) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val textColor = lerp(colors.error, if (isDark) Color.White else Color.Black, 0.10f)
    val text = when (warning) {
        EngineCutWarning.Offline -> stringResource(R.string.engine_cut_offline_warning)
        is EngineCutWarning.Moving -> warning.speed
            ?.let { stringResource(R.string.engine_cut_moving_warning, it) }
            ?: stringResource(R.string.engine_cut_moving_warning_no_speed)
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(SoltelematicSpacing.sm),
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.errorContainer, SoltelematicShapes.extraSmall)
            .padding(SoltelematicSpacing.md)
    ) {
        Icon(
            Icons.Filled.WarningAmber,
            contentDescription = null,
            tint = textColor,
            modifier = Modifier.size(SoltelematicIconSpec.small)
        )
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = textColor)
    }
}

