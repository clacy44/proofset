import { describe, expect, it } from 'vitest'
import { isHex } from '../../shared/color'
import { clientProblems } from './problems'
import {
  firstTemplateId,
  freeKitId,
  kitIdFor,
  kitNameProblem,
  logoFileProblem,
  logoLeftMessage,
  newKitNeeds,
  newKitRequest,
  NEW_KIT_IMAGE_STYLE
} from './newKit'
import { contrastRows } from './colors'

describe('a new brand kit', () => {
  it("makes the id from the name by the studio's own rule for ids", () => {
    expect(kitIdFor('Acme Foods', new Set())).toBe('acme-foods')
    expect(kitIdFor('  Café   Nord!! ', new Set())).toBe('cafe-nord')
    expect(kitIdFor('Larkwell', new Set(['migasol']))).toBe('larkwell')
    const id = kitIdFor('A'.repeat(100), new Set())
    expect(id).toHaveLength(64)
    expect(id).toMatch(/^[a-z0-9]+(-[a-z0-9]+)*$/)
  })

  it('numbers an id that another kit has, and keeps the number inside the 64 characters', () => {
    expect(kitIdFor('Larkwell', new Set(['larkwell']))).toBe('larkwell-2')
    expect(kitIdFor('Larkwell', new Set(['larkwell', 'larkwell-2']))).toBe('larkwell-3')
    const long = 'a'.repeat(64)
    const next = kitIdFor('a'.repeat(100), new Set([long]))
    expect(next).toHaveLength(64)
    expect(next.endsWith('-2')).toBe(true)
  })

  it('skips an id that still has assets, and keeps the first one that has none', async () => {
    const owned = new Set(['acme'])
    const hasAssets = async (id: string) => owned.has(id)
    expect(await freeKitId('Acme', new Set(), hasAssets)).toBe('acme-2')
    expect(await freeKitId('Acme', new Set(), async () => false)).toBe('acme')
    owned.add('acme-2')
    expect(await freeKitId('Acme', new Set(['acme-3']), hasAssets)).toBe('acme-4')
  })

  it('gives a name with no letter or digit an id the studio takes, and keeps a device name out', () => {
    expect(kitIdFor('日本', new Set())).toBe('brand-kit')
    expect(kitIdFor('!!!', new Set(['brand-kit']))).toBe('brand-kit-2')
    expect(kitIdFor('CON', new Set())).toBe('con-kit')
    expect(kitIdFor('com1', new Set())).toBe('com1-kit')
    expect(kitIdFor('Con Air', new Set())).toBe('con-air')
  })

  it('says what is missing before a kit can be made', () => {
    expect(newKitNeeds('', false)).toBe('Add a name and choose a logo.')
    expect(newKitNeeds('   ', true)).toBe('Add a name.')
    expect(newKitNeeds('Acme', false)).toBe('Choose a logo.')
    expect(newKitNeeds('Acme', true)).toBe('')
  })

  it('refuses a name another kit has, without regard to case or outer spaces', () => {
    expect(kitNameProblem('migasol ', ['MigaSol', 'Larkwell'])).toBe('A brand kit with this name already exists.')
    expect(kitNameProblem('Acme', ['MigaSol', 'Larkwell'])).toBeUndefined()
    expect(kitNameProblem('', ['MigaSol'])).toBeUndefined()
  })

  it('accepts the picture types the asset upload takes, by type or by ending', () => {
    expect(logoFileProblem({ name: 'logo.png', type: 'image/png' })).toBeUndefined()
    expect(logoFileProblem({ name: 'logo.jpg', type: 'image/jpeg' })).toBeUndefined()
    expect(logoFileProblem({ name: 'LOGO.JPEG', type: '' })).toBeUndefined()
    expect(logoFileProblem({ name: 'logo.gif', type: 'image/gif' })).toBe('Choose a PNG or JPEG picture.')
    expect(logoFileProblem({ name: 'notes.txt', type: '' })).toBe('Choose a PNG or JPEG picture.')
  })

  it("takes the first template of the catalogue, and the studio's own default when it lists none", () => {
    expect(firstTemplateId([{ id: 'orbit' }, { id: 'arch' }])).toBe('orbit')
    expect(firstTemplateId([])).toBe('diagonal')
  })

  it('makes a request with the typed name exactly, the logo as the primary one, and defaults that name nothing of another brand', () => {
    const r = newKitRequest({
      id: 'acme-foods',
      name: '  Acme Foods ',
      logoAssetId: 'ast_abc123def456',
      template: 'diagonal'
    })
    expect(r.id).toBe('acme-foods')
    expect(r.brand.name).toBe('Acme Foods')
    expect(r.meta.name).toBe('Acme Foods')
    expect(r.meta.logoAssets).toEqual({ primary: 'ast_abc123def456' })
    expect(r.brand.template).toBe('diagonal')
    expect(r.brand.imageStyle).toBe(NEW_KIT_IMAGE_STYLE)
    expect(r.brand.colors).toEqual({
      primary: '#191613',
      secondary: '#5B554C',
      surface: '#F3EEE4',
      ink: '#191613',
      onAccent: '#F3EEE4'
    })
    expect(r.brand.accentColor).toBe('#191613')
    expect(r.brand.textColor).toBe('#F3EEE4')
    expect(r.brand.adCopy).toEqual({})
    expect(r.brand.prohibitedWords).toEqual([])
    expect(r.brand.prohibitedWordsByLocale).toEqual({})
    expect(r.meta.voice + r.meta.guidelines).toBe('')
    expect(r.meta.approvedMessaging).toEqual([])
    expect(r.meta.packagingReferences).toEqual([])
    // left out on purpose: the studio's own prompt template and the font every kit starts with
    expect('promptTemplate' in r.brand).toBe(false)
    expect('typography' in r.brand).toBe(false)
    // what the form checks before a save is satisfied
    expect(clientProblems(r.brand)).toEqual({})
    // every colour is a colour the page accepts, and the pairs that are read together do read
    for (const c of Object.values(r.brand.colors!)) expect(isHex(c)).toBe(true)
    for (const row of contrastRows(r.brand)) expect(row.grade).toBe('good')
  })

  it('says the uploaded logo could not be removed, with no name: the kit it belongs to was never made, so there is nowhere to look for it', () => {
    expect(logoLeftMessage('The brand kit is not valid.')).toBe(
      'The brand kit is not valid. The uploaded logo could not be removed.'
    )
  })
})
