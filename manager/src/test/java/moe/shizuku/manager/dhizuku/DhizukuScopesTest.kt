package moe.shizuku.manager.dhizuku

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * DhizukuScopes.filterScopesForWrite 的纯 JVM 回归：
 * - 目录内已知 scope 保留；
 * - 系统当前已有、但目录未收录的 scope（如系统升级新增的 DELEGATION_*）必须保留，
 *   否则批量/模板写回会静默清掉用户原有的委派；
 * - 既不在目录、系统当前也没有的非法字符串丢弃（避免 setDelegatedScopes 抛异常）。
 */
class DhizukuScopesTest {

    private val known = DhizukuScopes.ALL.map { it.id }.toSet()

    @Test
    fun `unknown scope that exists on device is preserved`() {
        val result = DhizukuScopes.filterScopesForWrite(
            scopes = listOf(
                "delegation-permission-grant",
                "delegation-future-scope",
                "delegation-not-a-real-scope",
            ),
            known = known,
            current = setOf("delegation-cert-install", "delegation-future-scope"),
        )
        assertEquals(listOf("delegation-permission-grant", "delegation-future-scope"), result)
    }

    @Test
    fun `duplicates are removed`() {
        val result = DhizukuScopes.filterScopesForWrite(
            scopes = listOf("delegation-cert-install", "delegation-cert-install"),
            known = known,
            current = emptySet(),
        )
        assertEquals(listOf("delegation-cert-install"), result)
    }

    @Test
    fun `empty request clears all scopes`() {
        val result = DhizukuScopes.filterScopesForWrite(
            scopes = emptyList(),
            known = known,
            current = setOf("delegation-cert-install"),
        )
        assertEquals(emptyList<String>(), result)
    }
}
