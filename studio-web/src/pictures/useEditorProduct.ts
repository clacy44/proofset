import { useEditorEnv } from '../editor/context'

/** The product of the creative that is open in the editor: its id and name, its campaign and what the campaign holds for it. */
export function useEditorProduct() {
  const { campaign, ref } = useEditorEnv()
  const productId = ref.productId
  const product = campaign.campaign.brief.products.find((p) => p.id === productId)
  return { campaign, productId, productName: product?.name ?? productId, media: campaign.campaign.media[productId] }
}
