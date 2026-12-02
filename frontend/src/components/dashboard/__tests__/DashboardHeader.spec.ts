import { mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { describe, expect, it } from 'vitest'

import DashboardHeader from '@/components/dashboard/DashboardHeader.vue'

describe('DashboardHeader', () => {
  it('时间范围切换只发出目标范围，刷新保留当前范围', async () => {
    const wrapper = mount(DashboardHeader, {
      props: {
        title: '测试看板',
        range: '7d',
        updatedAt: '2026-10-13T10:00:00+08:00',
        loading: false,
      },
      global: { plugins: [ElementPlus] },
    })

    const rangeControl = wrapper.findComponent({ name: 'ElRadioGroup' })
    // Element Plus 真实 emit 的事件名是驼峰 update:modelValue；用连字符会触发
    // "neither declared in the emits option" 的假告警，也会与线上行为不一致。
    await rangeControl.vm.$emit('update:modelValue', '30d')
    expect(wrapper.emitted('update:range')?.[0]).toEqual(['30d'])

    await wrapper.find('button[aria-label="刷新数据"]').trigger('click')
    expect(wrapper.emitted('refresh')).toHaveLength(1)
  })
})
