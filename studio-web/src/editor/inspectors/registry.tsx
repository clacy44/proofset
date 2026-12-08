import type { ComponentType } from 'react'
import type { Layer, LayerType } from '../../api/types'
import { BadgeInspector } from './BadgeInspector'
import { CtaInspector } from './CtaInspector'
import { ImageInspector } from './ImageInspector'
import { LogoInspector } from './LogoInspector'
import { ShapeInspector } from './ShapeInspector'
import { TextInspector } from './TextInspector'
import type { InspectorProps } from './types'

/**
 * One inspector per layer type, each in its own file behind the same interface: a component that takes the selected
 * layer and a commit function. A type with no entry here has only the common inspector.
 */
export const INSPECTORS: Partial<Record<LayerType, ComponentType<InspectorProps<never>>>> = {
  text: TextInspector as unknown as ComponentType<InspectorProps<never>>,
  cta: CtaInspector as unknown as ComponentType<InspectorProps<never>>,
  badge: BadgeInspector as unknown as ComponentType<InspectorProps<never>>,
  logo: LogoInspector as unknown as ComponentType<InspectorProps<never>>,
  shape: ShapeInspector as unknown as ComponentType<InspectorProps<never>>,
  image: ImageInspector as unknown as ComponentType<InspectorProps<never>>,
}

export function inspectorFor(layer: Layer): ComponentType<InspectorProps<never>> | undefined {
  return INSPECTORS[layer.type]
}
