package com.zzu.zhizai.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.ecard.EcardClient
import com.zzu.zhizai.data.room.RoomBuilding
import com.zzu.zhizai.data.room.RoomCampus
import com.zzu.zhizai.data.room.RoomCatalogData
import kotlinx.coroutines.launch

/**
 * 宿舍绑定与多模态选房弹窗（支持自动读取绑定房间 / 离线6校区楼栋目录 / 在线房间树）
 */
@Composable
fun RoomPickerDialog(
    appGraph: AppGraph,
    onDismiss: () -> Unit,
    onSelected: (message: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableIntStateOf(0) } // 0=自动/离线目录, 1=在线房间树
    var isBusy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // 离线目录状态
    var catalog by remember { mutableStateOf<RoomCatalogData?>(null) }
    var selectedCampus by remember { mutableStateOf<RoomCampus?>(null) }
    var selectedBuilding by remember { mutableStateOf<RoomBuilding?>(null) }
    var roomFilter by remember { mutableStateOf("") }
    var pendingAcOptions by remember { mutableStateOf<Pair<String, List<String>>?>(null) } // roomNum to acIds

    // 在线房间树状态
    var onlineLevel by remember { mutableStateOf<EcardClient.LocationLevel?>(null) }
    var onlineScope by remember { mutableStateOf(EcardClient.LocationScope()) }
    var onlineBreadcrumbs by remember { mutableStateOf<List<String>>(emptyList()) }
    var pickedOnlineLightId by remember { mutableStateOf<String?>(null) }
    var pickedOnlineLightLabel by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { appGraph.electricityRepo.loadRoomCatalog() }
            .onSuccess {
                catalog = it
                selectedCampus = it.campuses.firstOrNull()
            }
            .onFailure { errorMsg = "离线房间表加载失败：${it.localizedMessage}" }
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text("绑定宿舍电表房间", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 430.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == 0,
                        onClick = { mode = 0; errorMsg = null },
                        label = { Text("一键/离线选房", fontSize = 12.sp) },
                    )
                    FilterChip(
                        selected = mode == 1,
                        onClick = {
                            mode = 1
                            errorMsg = null
                            if (onlineLevel == null) {
                                scope.launch {
                                    isBusy = true
                                    runCatching {
                                        appGraph.electricityRepo.fetchOnlineLocationLevel("area")
                                    }.onSuccess {
                                        onlineLevel = it
                                        onlineScope = EcardClient.LocationScope()
                                        onlineBreadcrumbs = emptyList()
                                    }.onFailure {
                                        errorMsg = it.localizedMessage ?: "在线查询需要已登录统一认证"
                                    }
                                    isBusy = false
                                }
                            }
                        },
                        label = { Text("在线树(含亿达)", fontSize = 12.sp) },
                    )
                }

                errorMsg?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                if (isBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (mode == 0) {
                    OutlinedButton(
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                isBusy = true
                                errorMsg = null
                                runCatching {
                                    val loc = appGraph.electricityRepo.autoBindDefaultRoom()
                                    runCatching { appGraph.electricityRepo.syncAll() }
                                    loc
                                }.onSuccess { loc ->
                                    appGraph.notifyWidgetsUpdated()
                                    onSelected("已自动绑定：${loc.shortName}")
                                }.onFailure { err ->
                                    errorMsg = err.localizedMessage ?: "自动读取失败，请先登录或手动选择"
                                }
                                isBusy = false
                            }
                        },
                    ) {
                        Text("⚡ 一键读取校园账号默认宿舍")
                    }

                    val acDialogData = pendingAcOptions
                    if (acDialogData != null && selectedBuilding != null) {
                        val (roomNum, acIds) = acDialogData
                        Text("该楼每房多空调表，请选择您的空调表：", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        LazyColumn(modifier = Modifier.height(180.dp)) {
                            items(acIds) { acId ->
                                ListItem(
                                    headlineContent = { Text("${selectedBuilding?.shortLabel(roomNum)} · 空调编号 ${acId.substringAfterLast('-')}") },
                                    supportingContent = { Text(acId, fontSize = 11.sp) },
                                    modifier = Modifier.clickable {
                                        val b = selectedBuilding ?: return@clickable
                                        scope.launch {
                                            isBusy = true
                                            appGraph.electricityRepo.selectOfflineRoom(b, roomNum, acId)
                                            runCatching { appGraph.electricityRepo.syncAll() }
                                            appGraph.notifyWidgetsUpdated()
                                            isBusy = false
                                            onSelected("已绑定 ${b.shortLabel(roomNum)}")
                                        }
                                    },
                                )
                            }
                            item {
                                TextButton(onClick = {
                                    val b = selectedBuilding ?: return@TextButton
                                    scope.launch {
                                        isBusy = true
                                        appGraph.electricityRepo.selectOfflineRoom(b, roomNum, null)
                                        runCatching { appGraph.electricityRepo.syncAll() }
                                        appGraph.notifyWidgetsUpdated()
                                        isBusy = false
                                        onSelected("仅绑定照明：${b.shortLabel(roomNum)}")
                                    }
                                }) {
                                    Text("暂不绑空调表")
                                }
                            }
                        }
                    } else if (catalog != null) {
                        val cat = catalog!!
                        val campus = selectedCampus ?: cat.campuses.firstOrNull()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            cat.campuses.take(4).forEach { c ->
                                FilterChip(
                                    selected = campus?.code == c.code,
                                    onClick = {
                                        selectedCampus = c
                                        selectedBuilding = null
                                        roomFilter = ""
                                    },
                                    label = { Text(c.name.removeSuffix("校区"), fontSize = 11.sp) },
                                )
                            }
                        }

                        if (selectedBuilding == null) {
                            val buildings = campus?.buildings.orEmpty()
                            Text("请选择楼栋（${campus?.name ?: ""}）：", fontSize = 12.sp)
                            LazyColumn(modifier = Modifier.height(200.dp)) {
                                items(buildings) { b ->
                                    ListItem(
                                        headlineContent = { Text(b.name, fontSize = 14.sp) },
                                        supportingContent = { Text("共 ${b.roomCount} 间宿舍", fontSize = 11.sp) },
                                        modifier = Modifier.clickable { selectedBuilding = b },
                                    )
                                }
                            }
                        } else {
                            val building = selectedBuilding!!
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("楼栋：${building.name}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                TextButton(onClick = { selectedBuilding = null; roomFilter = "" }) {
                                    Text("重选楼栋", fontSize = 12.sp)
                                }
                            }
                            OutlinedTextField(
                                value = roomFilter,
                                onValueChange = { roomFilter = it },
                                label = { Text("搜索寝室号 (如 212)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            val rooms = building.roomNumbers.filter {
                                roomFilter.isBlank() || it.contains(roomFilter.trim())
                            }
                            LazyColumn(modifier = Modifier.height(160.dp)) {
                                items(rooms) { r ->
                                    ListItem(
                                        headlineContent = { Text("${building.shortLabel(r)} ($r)") },
                                        modifier = Modifier.clickable {
                                            val acIds = if (building.acRuleIsExact()) building.acRoomIds(r) else emptyList()
                                            if (building.acPerRoom > 1 && acIds.size > 1) {
                                                pendingAcOptions = r to acIds
                                            } else {
                                                scope.launch {
                                                    isBusy = true
                                                    appGraph.electricityRepo.selectOfflineRoom(building, r)
                                                    runCatching { appGraph.electricityRepo.syncAll() }
                                                    appGraph.notifyWidgetsUpdated()
                                                    isBusy = false
                                                    onSelected("已绑定 ${building.shortLabel(r)}")
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // 在线逐级房间树
                    if (onlineBreadcrumbs.isNotEmpty()) {
                        Text(
                            text = onlineBreadcrumbs.joinToString(" > "),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    pickedOnlineLightLabel?.let { lbl ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("已选主表：$lbl（继续选空调表或直接点完成）", fontSize = 11.sp)
                        }
                    }
                    val level = onlineLevel
                    if (level != null) {
                        LazyColumn(modifier = Modifier.height(220.dp)) {
                            items(level.nodes) { node ->
                                ListItem(
                                    headlineContent = { Text(node.name, fontSize = 14.sp) },
                                    modifier = Modifier.clickable(enabled = !isBusy) {
                                        if (level.end) {
                                            scope.launch {
                                                isBusy = true
                                                val fullLabel = (onlineBreadcrumbs + node.name).joinToString(" ")
                                                if (fullLabel.contains("空调") && pickedOnlineLightId != null) {
                                                    appGraph.electricityRepo.setCustomRooms(
                                                        lightRoomId = pickedOnlineLightId,
                                                        lightLabel = pickedOnlineLightLabel,
                                                        acRoomId = node.id,
                                                        acLabel = fullLabel,
                                                    )
                                                } else {
                                                    appGraph.electricityRepo.setCustomRooms(
                                                        lightRoomId = node.id,
                                                        lightLabel = fullLabel,
                                                        acRoomId = appGraph.prefsStore.acRoomId,
                                                        acLabel = appGraph.prefsStore.acRoomLabel,
                                                    )
                                                    pickedOnlineLightId = node.id
                                                    pickedOnlineLightLabel = fullLabel
                                                }
                                                runCatching { appGraph.electricityRepo.syncAll() }
                                                appGraph.notifyWidgetsUpdated()
                                                isBusy = false
                                                onSelected("已在线绑定 $fullLabel")
                                            }
                                        } else {
                                            val nextType = level.nextLocationType ?: return@clickable
                                            val nextScope = onlineScope.with(level.locationType, node.id)
                                            scope.launch {
                                                isBusy = true
                                                errorMsg = null
                                                runCatching {
                                                    appGraph.electricityRepo.fetchOnlineLocationLevel(nextType, nextScope)
                                                }.onSuccess { next ->
                                                    onlineScope = nextScope
                                                    onlineBreadcrumbs = onlineBreadcrumbs + node.name
                                                    onlineLevel = next
                                                }.onFailure { err ->
                                                    errorMsg = err.localizedMessage ?: "加载下一级失败"
                                                }
                                                isBusy = false
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                    TextButton(
                        enabled = !isBusy,
                        onClick = {
                            scope.launch {
                                isBusy = true
                                runCatching { appGraph.electricityRepo.fetchOnlineLocationLevel("area") }
                                    .onSuccess {
                                        onlineLevel = it
                                        onlineScope = EcardClient.LocationScope()
                                        onlineBreadcrumbs = emptyList()
                                    }
                                isBusy = false
                            }
                        },
                    ) {
                        Text("从校区重新开始选择")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !isBusy, onClick = onDismiss) {
                Text("关闭")
            }
        },
    )
}
