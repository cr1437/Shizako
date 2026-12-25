package moe.shizuku.manager.home

import moe.shizuku.manager.R
import org.junit.Assert.assertEquals
import org.junit.Test

class ActivationHubStateTest {

    @Test
    fun statusFollowsServiceAndDhizukuAxes() {
        assertEquals(
            ActivationHubStatus.ALL_ACTIVE,
            ActivationHubState(serviceRunning = true, dhizukuActive = true).status,
        )
        assertEquals(
            ActivationHubStatus.SERVICE_ONLY,
            ActivationHubState(serviceRunning = true, dhizukuActive = false).status,
        )
        assertEquals(
            ActivationHubStatus.DHIZUKU_ONLY,
            ActivationHubState(serviceRunning = false, dhizukuActive = true).status,
        )
        assertEquals(
            ActivationHubStatus.NONE,
            ActivationHubState(serviceRunning = false, dhizukuActive = false).status,
        )
    }

    @Test
    fun copyMatchesState() {
        val allActive = ActivationHubState(serviceRunning = true, dhizukuActive = true)
        assertEquals(R.string.activation_hub_desc_all_active, allActive.descriptionRes())
        assertEquals(R.string.activation_hub_action_manage, allActive.actionRes())

        val serviceOnly = ActivationHubState(serviceRunning = true, dhizukuActive = false)
        assertEquals(R.string.activation_hub_desc_service_only, serviceOnly.descriptionRes())
        assertEquals(R.string.activation_hub_action_options, serviceOnly.actionRes())

        val dhizukuOnly = ActivationHubState(serviceRunning = false, dhizukuActive = true)
        assertEquals(R.string.activation_hub_desc_dhizuku_only, dhizukuOnly.descriptionRes())
        assertEquals(R.string.activation_hub_action_start_service, dhizukuOnly.actionRes())

        val none = ActivationHubState(serviceRunning = false, dhizukuActive = false)
        assertEquals(R.string.activation_hub_desc_not_running, none.descriptionRes())
        assertEquals(R.string.activation_hub_action_open, none.actionRes())
    }
}
