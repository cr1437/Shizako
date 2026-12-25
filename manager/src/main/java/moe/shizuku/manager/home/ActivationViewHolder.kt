package moe.shizuku.manager.home

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import moe.shizuku.manager.MainActivity
import moe.shizuku.manager.R
import moe.shizuku.manager.databinding.HomeActivationItemBinding
import moe.shizuku.manager.databinding.HomeItemContainerBinding
import rikka.recyclerview.BaseViewHolder
import rikka.recyclerview.BaseViewHolder.Creator

/**
 * 首页「一站式激活」入口卡。
 *
 * 首页只保留**一个入口**（对齐 Shizuku 的做法）：按「服务是否在运行 × Dhizuku 是否激活」
 * 真实状态显示说明与按钮文案，点击后统一进入一站式激活页 —— Root / 无线调试 / 电脑 ADB /
 * Dhizuku 四种方式、分步教程、切换与撤销都在那一页里，首页不再铺开一堆按钮。
 *
 * 全部激活时按钮是「管理激活」而不是「开始激活」；仅 Dhizuku 激活时说明服务未运行。
 */
class ActivationViewHolder(private val binding: HomeActivationItemBinding, root: View) :
    BaseViewHolder<ActivationHubState>(root) {

    companion object {
        val CREATOR = Creator<ActivationHubState> { inflater: LayoutInflater, parent: ViewGroup? ->
            val outer = HomeItemContainerBinding.inflate(inflater, parent, false)
            val inner = HomeActivationItemBinding.inflate(inflater, outer.root, true)
            ActivationViewHolder(inner, outer.root)
        }
    }

    init {
        binding.activationActionButton.setOnClickListener { v ->
            v.context.startActivity(
                MainActivity.destinationIntent(v.context, R.id.activation_fragment)
            )
        }
    }

    override fun onBind() {
        val state = data ?: return
        binding.activationHubDesc.setText(state.descriptionRes())
        binding.activationActionButton.setText(state.actionRes())
    }
}
