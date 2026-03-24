package realGaneScene

import de.fabmax.kool.KoolApplication           // KoolApplication - запускает Kool-приложение (окно + цикл рендера)
import de.fabmax.kool.addScene                  // addScene - функция "добавь сцену" в приложение (у тебя она просила отдельный импорт)
import de.fabmax.kool.math.Vec3f                // Vec3f - 3D-вектор (x, y, z), как координаты / направление
import de.fabmax.kool.math.deg                  // deg - превращает число в "градусы" (угол)
import de.fabmax.kool.modules.audio.synth.SampleNode
import de.fabmax.kool.scene.*                   // scene.* - Scene, defaultOrbitCamera, addColorMesh, lighting и т.д.
import de.fabmax.kool.modules.ksl.KslPbrShader  // KslPbrShader - готовый PBR-шейдер (материал)
import de.fabmax.kool.util.Color                // Color - цвет (RGBA)
import de.fabmax.kool.util.Time                 // Time.deltaT - сколько секунд прошло между кадрами
import de.fabmax.kool.pipeline.ClearColorLoad   // ClearColorLoad - режим: "не очищай экран, оставь то что уже нарисовано"
import de.fabmax.kool.modules.ui2.*             // UI2: addPanelSurface, Column, Row, Button, Text, dp, remember, mutableStateOf

// Flow корутины
import kotlinx.coroutines.launch                    // запуск корутин
import kotlinx.coroutines.flow.MutableSharedFlow    // радиостанция событий
import kotlinx.coroutines.flow.SharedFlow           // чтение для подписчиков
import kotlinx.coroutines.flow.MutableStateFlow     // табло состояний
import kotlinx.coroutines.flow.StateFlow            // только для чтения
import kotlinx.coroutines.flow.asSharedFlow         // отдать наружу только SharedFlow
import kotlinx.coroutines.flow.asStateFlow          // отдать только StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.flatMapLatest

enum class QuestState {
    START,
    WAIT_HERB,
    GOOD_END,
    EVIL_END
}

// Типы объектов игрового мира
enum class WorldObjectType{
    ALCHEMIST,
    HERB_SOURCE
}

// Описание объектов в игрровом мире
data class WorldObjectDef(
    val id: String,
    val type: WorldObjectType,
    val x: Float,
    val z: Float,
    val interactRadius: Float
)

data class NpcMemory(
    val hasMet: Boolean, // встретил или нет
    val timesTalked: Int, // cколько раз уже поговорил
    val receivedHerb: Boolean
)

data class PlayerState(
    val playerId: String,
    val posX: Float,
    val posZ: Float,
    val questState: QuestState,
    val inventory: Map<String, Int>, //примитивный словарь
    val alchemistMemory: NpcMemory,
    val currentAreaId: String?,
    val hintText: String,
)

// Вспомогательные функции
fun herbCount(player: PlayerState): Int{ //> даёт количество herb
    return player.inventory["herb"] ?: 0
}

fun distance2d(ax: Float, az: Float, bx: Float, bz: Float): Float{
    // sqrt((dx * dx) + (dz * dz))
    val dx = ax - bx
    val dz = az - bz
    return kotlin.math.sqrt(dx*dx + dz*dz)
}

fun initialPlayerState(playerId: String): PlayerState {
    return if(playerId == "Stas"){
        PlayerState(
            "Stas",
            0f,
            0f,
            QuestState.START,
            emptyMap(),
            NpcMemory(
                true,
                2,
                false
            ),
            null,
            "Подойди к одной из локаций"
        )
    }else{
        PlayerState(
            "Oleg",
            0f,
            0f,
            QuestState.START,
            emptyMap(),
            NpcMemory
                false,
                0,
                false
            ),
            null,
            "Подойди к одной из локаций"
        )
    }
}

data class DialogueOption(
    val id: String,
    val text: String
)

data class DialogueView(
    val npcId: String,
    val text: String,
    val options: List<DialogueOption>
)

fun buildAlchemistDialogue(player: PlayerState): DialogueView{
    val herbs = herbCount(player)
    val memory = player.alchemistMemory

    return when(player.questState){
        QuestState.START -> {
            val greeting =
                if (!memory.hasMet) {
                    "Привет, ты кто"
                }else{
                    "Ну что ${player.playerId} я жду?!"
                }
            DialogueView(
                "Алхимик",
                "$greeting\nТащи траву",
                listOf(
                    DialogueOption("accept_help", "Акей"),
                    DialogueOption("threat", "Нит, ты давай")
                )
            )
        }
        QuestState.WAIT_HERB -> {
            if (herbs < 3) {
                DialogueView(
                    npcId = "Алхимик",
                    text = "Мало, мне надо 4 вщто",
                    options = emptyList<>()
                )
            }else{
                DialogueView(
                    npcId = "Алхимик",
                    text = "спс",
                   options = listOf(
                        DialogueOption("give_herb", "Отдать 4 травы")б
                    )
                )
            }
        }
        QuestState.GOOD_END -> {
            val text =
                if (memory.receivedHerb){
                    "Ну что, похимичим?!"
                }else{
                    "Ты завершил квест, но память не обновилась, капут"
                }
            DialogueView(
                npcId = "Алхимик",
                text = text,
                options = emptyList()
            )
        }
        QuestState.EVIL_END -> {
            DialogueView(
                npcId = "Алхимик",
                text = "я с тобой больше не дружу",
                options = emptyList()
            )
        }
    }
}

sealed interface GameCommand{
    val playerId: String
}

data class CmdMovePlayer(
    override val: playerId : String,
    val dx: Float,
    val dz: float,
): GameCommand

data class CmdInteract(
    override val playerId: String,
): GameCommand

data class CmdChooseDialogueOption(
    override val playerId: String,
    val optionId: String
): GameCommand

data class CmdResetPlayer(
    override val playerId: String
): GameCommand

seatled interface GameEvent {
    val playerId: String
}

data class EnteredArea(
    override val playerId: String,
    val areaId: String
): GameCommand

data class LeftArea(
    override val playerId: String,
    val areaId: String
): GameCommand

data class InteractedWithNpc(
    override val playerId: String,
    val npcId: String
): GameCommand

data class InteractedWithHerbSource(
    override val playerId: String,
    val sourceId: String
): GameCommand

data class InventoryChanged(
    override val playerId: String,
    val itemId: String,
    val newCount: Int
): GameCommand

data class QuestStateChanged(
    override val playerId: String,
    val newState: QuestState
): GameCommand

data class NpcMemoryChanged(
    override val playerId: String,
    val memory: NpcMemory
): GameCommand

data class ServerMessage(
    override val playerId: String,
    val text: String
): GameCommand

class GameServer{
    val worldObjects = listOf(
       WorldObjectDef(
            id = "Alchemist"
            type = WorlfObjectType.ALCHEMIST,
            x = -3f,
            z = 0f,
            interactRadius = 1.7f
        ),
        WorldObjectDef(
            id = "herb_source"
            type = WorlfObjectType.HERB_SOURCE,
            x = 3f,
            z = 0f,
            interactRadius = 1.7f
        )

    private  val _events = MutableSharedFlow<questDependence.GameEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<GameEvent> = _events.asSharedFlow()

    private val _command = MutableSharedFlow<questDependence.GameCommand>(extraBufferCapacity = 64)
    val commands: SharedFlow<questDependence.GameCommand> = _command.asSharedFlow()

    fun trySend(cmd: questDependence.GameCommand): Boolean = _command.tryEmit(cmd)

    private val _players = MutableStateFlow(
        mapOf(
            "Oleg" to InitialPlayerState(playerId = "Oleg"),
            "Stas" to InitialPlayerState(playerId = "Stas"),
        )
    )
    val players: StateFlow<Map<String, PlayerState>> = _players.asStateFlow()

    fun start(scope: kotlinx.coroutines.CoroutineScope, questSystem: QuestSystem){
        scope.launch {
            commands.collect{cmd ->
                processCommand(cmd, questSystem)
            }
        }
    }
    private fun setPlayerState(playerId: String, data: PlayerState){
        val map = _players.value.toMutableMap()
        map[playerId] = data
        _players.value = map.toMap()
    }
    private fun getPlayerData(playerId: String): PlayerState {
        return _players.value[playerId] ?: InitialPlayerState(playerId)
    }

    private fun updatePlayer(playerId: String, change: (PlayerState) -> PlayerState){
        val oldMap = _players.value
        val oldPlayer = oldMap[playerId] ?: return

        val newPlayer = change(OldPlayer)

        val newMap = oldMap.toMutableMap()
        newMap[playerId] = newPlayer
        _players.value = newMap.toMap
    }

    private fun nearestObject(player: PlayerState): WorldObjectDef? {
        val candidates = worldObjects.filter { obj ->
            distance2d(ax = player.posX, az = player.posZ, bx = obj.x, bz = obj.z) <= obj.InteractRadius
        }

        return candidates.minByOrNull { obj ->
            distance2d(ax = player.posX, az = player.posZ, bx = obj.x, bz = obj.z) <= obj.InteractRadius
        }

        // minBy берет ближайший предмет по расстоянию до игрока
        // OrNull - если таких объектов не найдено - вернуть null
    }
    private suspend fun refreshPlayerArea(playerId: String){
        val player = getPlayerData(playerId)
        val nearest = nearestObject(player)

        val oldAreaId = player.currentAreaId
        val newAreaId = nearest?.id

        if(oldAreaId == newAreaId){
            val newHint =
                when (newAreaId) {
                    "alchemist" -> "Подойди и нажми по алхимику"
                    "herb_course" -> "Собери траву"
                    else -> "Подойди к одной их локаций"
                }
            updatePlayer(playerId) {p -> p.copy(hintText = newHint)}
            return
        }

        if (oldAreaId != null){
            _events.emit(value = LeftArea(playerId, oldAreaId))
        }

        if (newAreaId != null){
            _events.emit(value = EnteredArea(playerId, newAreaId))
        }

        val newHint =
            when (newAreaId) {
                "alchemist" -> "Подойди и нажми по алхимику"
                "herb_course" -> "Собери траву"
                else -> "Подойди к одной их локаций"
            updatePlayer(playerId) {p ->
                p.copy(
                    hintText = newHint
                    currentAreaId = newAreaID
                )
            }
    }
        private suspend fun processCommand(cmd: GameCommand){
            when(cmd) {
                is CmdMovePlayer ->{
                    updatePlayer(cmd.playerId) { p ->
                        p.copy(
                            posX = p.posX + cmd.dx
                            posZ = p.posZ + cmd.dz
                        )
                }
                    refreshPlayerArea(cmd.playerId)
            }

        }        }
}
