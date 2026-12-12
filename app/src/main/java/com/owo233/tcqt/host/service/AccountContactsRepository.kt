package com.owo233.tcqt.host.service

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import com.owo233.tcqt.core.config.ContactTargetType
import com.owo233.tcqt.core.config.SelectedFriendTarget
import com.owo233.tcqt.core.config.SelectedGroupTarget
import com.owo233.tcqt.core.log.Log
import com.owo233.tcqt.host.QQInterfaces
import com.tencent.common.app.AppInterface
import com.tencent.mobileqq.app.face.IFaceDecoder
import com.tencent.mobileqq.avatar.api.IQQAvatarService
import com.tencent.mobileqq.avatar.listener.DecodeTaskCompletionListener
import com.tencent.mobileqq.qroute.QRoute
import com.tencent.qqnt.kernel.nativeinterface.AvatarSize
import com.tencent.qqnt.kernel.nativeinterface.BuddyListCategory
import com.tencent.qqnt.kernel.nativeinterface.BuddyListReqType
import com.tencent.qqnt.kernel.nativeinterface.GroupSimpleInfo
import com.tencent.qqnt.kernel.nativeinterface.GroupStatus
import com.tencent.qqnt.kernel.nativeinterface.IKernelGroupListener
import com.tencent.qqnt.troop.ITroopListRepoApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import mqq.app.MobileQQ
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.seconds

data class AccountContactItem(
    val type: ContactTargetType,
    val accountId: String,
    val targetKey: String,
    val displayName: String,
    val secondaryName: String = "",
    val uin: String = "",
    val rawName: String = "",
    val remarkName: String = "",
) {
    val stableKey: String get() = "${type.prefix}:$targetKey"

    fun toSelectedGroup(): SelectedGroupTarget = SelectedGroupTarget(
        groupCode = targetKey,
        groupName = rawName,
        remarkName = remarkName,
    )

    fun toSelectedFriend(): SelectedFriendTarget = SelectedFriendTarget(
        uid = targetKey,
        uin = uin,
        nick = rawName,
        remark = remarkName,
    )
}

data class AccountContactsSnapshot(
    val accountUin: String,
    val groups: List<AccountContactItem>,
    val friends: List<AccountContactItem>,
)

/**
 * Reusable host data source for the current logged-in account's groups and friends.
 *
 * Verified against QQ 9.3.95.44050:
 * - Groups: [ITroopListRepoApi.getSortedJoinedValidTroopInfoFromCache], falling back to
 *   [com.tencent.qqnt.kernel.nativeinterface.IKernelGroupService.getGroupList].
 * - Friends: [com.tencent.qqnt.kernel.nativeinterface.IKernelBuddyService.getBuddyListFromCache] /
 *   `getBuddyListV2` paired with [com.tencent.qqnt.kernel.nativeinterface.IKernelProfileService.getCoreInfo].
 */
internal object AccountContactsRepository {

    private const val PROFILE_BATCH_SIZE = 200
    private val FETCH_TIMEOUT = 8.seconds

    @Volatile
    private var cachedSnapshot: AccountContactsSnapshot? = null

    suspend fun loadContacts(forceRefresh: Boolean = false): AccountContactsSnapshot =
        withContext(Dispatchers.IO) {
            val currentUin = runCatching { QQInterfaces.currentUin }.getOrDefault("")
            if (!forceRefresh) {
                cachedSnapshot?.takeIf { it.accountUin == currentUin && currentUin.isNotEmpty() }
                    ?.let { return@withContext it }
            }
            val runtime = MobileQQ.getMobileQQ().peekAppRuntime()
            check(runtime != null && runtime.isLogin) { "当前账号未登录" }
            val groups = loadGroups()
            val friends = loadFriends()
            AccountContactsSnapshot(
                accountUin = currentUin.ifEmpty { runtime.currentAccountUin.orEmpty() },
                groups = groups,
                friends = friends,
            ).also { cachedSnapshot = it }
        }

    private suspend fun loadGroups(): List<AccountContactItem> {
        val fromRepo = runCatching {
            QRoute.api(ITroopListRepoApi::class.java)
                .getSortedJoinedValidTroopInfoFromCache()
                .mapNotNull { info ->
                    val uin = info.troopuin?.trim().orEmpty()
                    if (uin.isEmpty()) return@mapNotNull null
                    val remark = info.troopRemark?.trim().orEmpty()
                    val rawName = info.troopNameFromNT?.trim().orEmpty()
                        .ifEmpty { info.troopname?.trim().orEmpty() }
                    val display = remark.ifEmpty { rawName }.ifEmpty { uin }
                    val secondary = if (remark.isNotEmpty() && rawName.isNotEmpty() && remark != rawName) rawName else ""
                    AccountContactItem(
                        type = ContactTargetType.GROUP,
                        accountId = uin,
                        targetKey = uin,
                        displayName = display,
                        secondaryName = secondary,
                        uin = uin,
                        rawName = rawName,
                        remarkName = remark,
                    )
                }
        }.getOrElse {
            Log.w("ITroopListRepoApi unavailable, falling back to IKernelGroupService", it)
            emptyList()
        }
        if (fromRepo.isNotEmpty()) return fromRepo.distinctBy { it.targetKey }

        return loadGroupsFromKernel()
    }

    private suspend fun loadGroupsFromKernel(): List<AccountContactItem> {
        val groupService = NTServiceFetcher.kernelService.wrapperSession.groupService
        val rawGroups = withTimeoutOrNull(FETCH_TIMEOUT) {
            suspendCancellableCoroutine { cont ->
                var listenerId = 0L
                val proxy = Proxy.newProxyInstance(
                    IKernelGroupListener::class.java.classLoader,
                    arrayOf(IKernelGroupListener::class.java),
                ) { _, method, args ->
                    if (method.name == "onGroupListUpdate" && cont.isActive) {
                        val list = (args?.getOrNull(1) as? List<*>)
                            ?.filterIsInstance<GroupSimpleInfo>()
                            .orEmpty()
                        if (list.isNotEmpty()) {
                            if (listenerId != 0L) runCatching { groupService.removeKernelGroupListener(listenerId) }
                            cont.resume(list)
                        }
                    }
                    null
                } as IKernelGroupListener
                listenerId = groupService.addKernelGroupListener(proxy)
                cont.invokeOnCancellation {
                    if (listenerId != 0L) runCatching { groupService.removeKernelGroupListener(listenerId) }
                }
                groupService.getGroupList(false) { code, _ ->
                    if (code != 0 && cont.isActive) {
                        if (listenerId != 0L) runCatching {
                            groupService.removeKernelGroupListener(
                                listenerId
                            )
                        }
                        cont.resume(emptyList())
                    }
                }
            }
        }.orEmpty()

        return rawGroups
            .filter { it.groupCode > 0L && it.groupStatus != GroupStatus.KDELETE }
            .map { info ->
                val uin = info.groupCode.toString()
                val remark = info.remarkName?.trim().orEmpty()
                val rawName = info.groupName?.trim().orEmpty()
                val display = remark.ifEmpty { rawName }.ifEmpty { uin }
                val secondary = if (remark.isNotEmpty() && rawName.isNotEmpty() && remark != rawName) rawName else ""
                AccountContactItem(
                    type = ContactTargetType.GROUP,
                    accountId = uin,
                    targetKey = uin,
                    displayName = display,
                    secondaryName = secondary,
                    uin = uin,
                    rawName = rawName,
                    remarkName = remark,
                )
            }
            .distinctBy { it.targetKey }
    }

    private suspend fun loadFriends(): List<AccountContactItem> {
        val session = NTServiceFetcher.kernelService.wrapperSession
        val buddyService = session.buddyService
        val profileService = session.profileService

        var categories: List<BuddyListCategory> = runCatching {
            buddyService.getBuddyListFromCache("TCQT", BuddyListReqType.KNOMAL).orEmpty()
        }.getOrDefault(emptyList())

        if (categories.isEmpty()) {
            categories = withTimeoutOrNull(FETCH_TIMEOUT) {
                suspendCancellableCoroutine { cont ->
                    buddyService.getBuddyListV2(
                        "TCQT",
                        false,
                        BuddyListReqType.KNOMAL
                    ) { _, _, list ->
                        if (cont.isActive) cont.resume(list.orEmpty())
                    }
                }
            }.orEmpty()
        }

        val uids = LinkedHashSet<String>()
        for (category in categories) {
            category.buddyUids?.forEach { uid ->
                val trimmed = uid?.trim().orEmpty()
                if (trimmed.isNotEmpty()) uids.add(trimmed)
            }
        }
        if (uids.isEmpty()) return emptyList()

        val result = ArrayList<AccountContactItem>(uids.size)
        val uidList = uids.toList()
        for (start in uidList.indices step PROFILE_BATCH_SIZE) {
            val batch = ArrayList(uidList.subList(start, minOf(start + PROFILE_BATCH_SIZE, uidList.size)))
            val cores = runCatching {
                profileService.getCoreInfo("TCQT", batch).orEmpty()
            }.getOrDefault(emptyMap())
            for (uid in batch) {
                val core = cores[uid]
                val uin = core?.uin?.takeIf { it > 0L }?.toString().orEmpty()
                val remark = core?.remark?.trim().orEmpty()
                val nick = core?.nick?.trim().orEmpty()
                val display = remark.ifEmpty { nick }.ifEmpty { uin }.ifEmpty { uid }
                val secondary = if (remark.isNotEmpty() && nick.isNotEmpty() && remark != nick) nick else ""
                result.add(
                    AccountContactItem(
                        type = ContactTargetType.FRIEND,
                        accountId = uin.ifEmpty { uid },
                        targetKey = uid,
                        displayName = display,
                        secondaryName = secondary,
                        uin = uin,
                        rawName = nick,
                        remarkName = remark,
                    )
                )
            }
        }
        return result
    }
}

/**
 * Reusable QQ avatar loader backed by QQ's [IQQAvatarService] / [IFaceDecoder]
 * (verified in QQ 9.3.95.44050: faceType 1 = friend, faceType 4 = troop), with
 * local [com.tencent.qqnt.kernel.nativeinterface.IKernelAvatarService] path fallback.
 */
internal class HostAvatarLoader(
    private val onAvatarReady: (stableKey: String, bitmap: Bitmap) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingByDecoderKey = ConcurrentHashMap<String, String>()
    private val decoder: IFaceDecoder?

    init {
        decoder = runCatching {
            val app = MobileQQ.getMobileQQ().peekAppRuntime() as? AppInterface ?: return@runCatching null
            val service = app.getRuntimeService(IQQAvatarService::class.java, "")
            service.getInstance(app)?.also { faceDecoder ->
                faceDecoder.setDecodeTaskCompletionListener(
                    DecodeTaskCompletionListener { _, type, uin, avatar ->
                        if (avatar == null || uin.isNullOrEmpty()) return@DecodeTaskCompletionListener
                        val stableKey = pendingByDecoderKey.remove(decoderKey(type, uin)) ?: return@DecodeTaskCompletionListener
                        mainHandler.post { onAvatarReady(stableKey, avatar) }
                    }
                )
            }
        }.getOrNull()
    }

    fun request(contact: AccountContactItem): Bitmap? {
        val faceType = if (contact.type == ContactTargetType.GROUP) FACE_TYPE_TROOP else FACE_TYPE_FRIEND
        val faceDecoder = decoder
        if (faceDecoder != null && contact.accountId.all(Char::isDigit)) {
            if (faceDecoder.isPausing) faceDecoder.resume()
            val cached = runCatching { faceDecoder.getBitmapFromCache(faceType, contact.accountId) }.getOrNull()
            if (cached != null) return cached
            pendingByDecoderKey[decoderKey(faceType, contact.accountId)] = contact.stableKey
            runCatching { faceDecoder.requestDecodeFace(contact.accountId, faceType, true) }
            return null
        }
        return loadFromKernelPath(contact)
    }

    private fun loadFromKernelPath(contact: AccountContactItem): Bitmap? = runCatching {
        val avatarService = NTServiceFetcher.kernelService.wrapperSession.avatarService
        val path = when (contact.type) {
            ContactTargetType.GROUP -> contact.accountId.toLongOrNull()
                ?.let { avatarService.getGroupAvatarPath(it, AvatarSize.SMALL) }
            ContactTargetType.FRIEND -> avatarService.getAvatarPath(contact.targetKey, AvatarSize.SMALL)
        }.orEmpty()
        if (path.isEmpty()) return@runCatching null
        val file = File(path)
        if (!file.isFile) return@runCatching null
        BitmapFactory.decodeFile(file.absolutePath)
    }.getOrNull()

    fun close() {
        pendingByDecoderKey.clear()
        runCatching { decoder?.destory() }
    }

    private companion object {
        const val FACE_TYPE_FRIEND = 1
        const val FACE_TYPE_TROOP = 4

        fun decoderKey(type: Int, uin: String): String = "$type:$uin"
    }
}
