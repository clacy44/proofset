/* Builders for the tests of the Models part and for the style guide. No screen of the studio imports them. */
import type { ModelSettingView, ModelSettingsView } from '../api/models'

const entry = (over: Partial<ModelSettingView> & Pick<ModelSettingView, 'setting' | 'default'>): ModelSettingView => ({
  source: 'none',
  editable: true,
  listable: false,
  effective: over.default,
  ...over
})

/** The eight settings of a studio that has none set: every one at its default, every one editable. */
export const BLANK_MODELS: ModelSettingsView = {
  settings: [
    entry({ setting: 'LAYOUT_PROVIDER', choices: ['gemini', 'openai'], default: 'gemini' }),
    entry({ setting: 'GEMINI_LAYOUT_LOOK', choices: ['on', 'record', 'off'], default: 'on' }),
    entry({ setting: 'GEMINI_LAYOUT_MODEL', provider: 'gemini', default: 'gemini-4-hydrogen' }),
    entry({
      setting: 'GEMINI_LAYOUT_THINKING',
      provider: 'gemini',
      choices: ['low', 'medium', 'high', 'xhigh'],
      default: 'medium'
    }),
    entry({ setting: 'GEMINI_IMAGE_MODEL', provider: 'gemini', default: 'gemini-nano-banana-2.1' }),
    entry({ setting: 'OPENAI_LAYOUT_MODEL', provider: 'openai', default: 'gpt-6.2-sol' }),
    entry({
      setting: 'OPENAI_LAYOUT_THINKING',
      provider: 'openai',
      choices: ['low', 'medium', 'high', 'xhigh'],
      default: 'medium'
    }),
    entry({ setting: 'OPENAI_IMAGE_MODEL', provider: 'openai', default: 'gpt-image-2.5-sunburst' })
  ]
}

/** One setting of a list, by its name. */
export function settingOf(list: ModelSettingsView, name: string): ModelSettingView {
  const found = list.settings.find((s) => s.setting === name)
  if (!found) throw new Error('No setting named ' + name)
  return found
}

/** The list with one setting changed. */
export const withSetting = (
  list: ModelSettingsView,
  name: string,
  over: Partial<ModelSettingView>
): ModelSettingsView => ({
  ...list,
  settings: list.settings.map((s) => (s.setting === name ? { ...s, ...over } : s))
})

/** A setting kept in the settings file: its text is the value and what is in effect. */
export const savedIn = (list: ModelSettingsView, name: string, value: string): ModelSettingsView =>
  withSetting(list, name, { source: 'file', value, effective: value })
