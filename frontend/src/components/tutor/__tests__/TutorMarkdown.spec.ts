import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import TutorMarkdown from '@/components/tutor/TutorMarkdown.vue'

describe('TutorMarkdown', () => {
  it('渲染标题、加粗、斜体、行内代码、无序/有序列表与代码块', () => {
    const content = [
      '### 排查思路',
      '请先确认 **循环边界** 与 *步长*，再检查 `arr[i]`。',
      '',
      '- 检查 `n == 0` 的空输入',
      '- 确认 **索引不越界**',
      '',
      '1. 打印中间变量',
      '2. 核对期望输出',
      '',
      '```python',
      'for i in range(n):',
      '    print(i)',
      '```',
    ].join('\n')

    const wrapper = mount(TutorMarkdown, { props: { content } })

    expect(wrapper.get('.md__heading').text()).toBe('排查思路')
    expect(wrapper.findAll('strong').map((el) => el.text())).toEqual(['循环边界', '索引不越界'])
    expect(wrapper.get('em').text()).toBe('步长')
    expect(wrapper.findAll('p code, li code').map((el) => el.text())).toEqual(['arr[i]', 'n == 0'])
    expect(wrapper.findAll('ul li')).toHaveLength(2)
    expect(wrapper.findAll('ol li')).toHaveLength(2)
    expect(wrapper.get('pre code').text()).toBe('for i in range(n):\n    print(i)')
    expect(wrapper.text()).not.toContain('**')
  })

  it('严格防 XSS：不解析原始 HTML 与危险标签，原样按文本转义展示', () => {
    const payload =
      '**提示** <img src=x onerror=alert(1)> <script>window.__xss=1</script> <a href="javascript:alert(1)">点我</a>'
    const wrapper = mount(TutorMarkdown, { props: { content: payload } })

    expect(wrapper.find('strong').text()).toBe('提示')
    expect(wrapper.find('img').exists()).toBe(false)
    expect(wrapper.find('script').exists()).toBe(false)
    expect(wrapper.find('a').exists()).toBe(false)
    expect(wrapper.text()).toContain('<script>window.__xss=1</script>')
    expect(wrapper.text()).toContain('<img src=x onerror=alert(1)>')
  })

  it('未闭合的代码围栏也能安全回退为代码块而不丢内容', () => {
    const wrapper = mount(TutorMarkdown, {
      props: { content: '示例：\n```java\nint x = 1;' },
    })

    expect(wrapper.get('p').text()).toBe('示例：')
    expect(wrapper.get('pre code').text()).toBe('int x = 1;')
  })
})
