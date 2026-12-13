/*
 * The studio API: the delivery webhook. This file is the one place that knows the wire shapes of its routes
 * (GET, PUT and DELETE /api/settings/delivery, POST /api/settings/delivery/test, and GET and POST
 * /api/campaigns/{cid}/exports/{exportId}/delivery), so a change in the studio's answers is corrected here and nowhere else.
 *
 * The studio never sends the address or the key back: no field of any answer holds either, or a part of either (the host of the
 * address is the most it says). Both are typed once and sent once, as the JSON body of the PUT. Neither is put in an address, a header, a
 * stored value or an error. A field with no value is left out of an answer, not sent as null.
 */
import { type RequestOptions, isApiError, request, seg } from './http'
import type { JobStarted } from './types'

/** What the studio says about the webhook: whether one is set, and where it delivers (the host, never the address). */
export interface DeliverySettingsView {
  configured: boolean
  /** The address's host, with the port when it is not the scheme's default. Absent (not null) when nothing is set. */
  host?: string
  /** False when the studio cannot change the webhook here: started without a settings file, or the file is in an unsafe place. */
  editable: boolean
  /** Why it cannot be changed here, in the studio's own words. Absent unless the studio cannot change it. */
  lockedReason?: string
}

/** What the test post came to: the webhook answered with a receipt, did not say, refused the key, or could not be used. */
export type WebhookTestOutcome = 'delivered' | 'notConfirmed' | 'refused' | 'failed'

export interface WebhookTestView {
  outcome: WebhookTestOutcome
  /** The studio's own sentence for the outcome; shown as it arrives. */
  sentence: string
}

/**
 * Where a creative (or the summary) of an export stands. The summary is one of waiting, delivered, failed and notConfirmed. A word the
 * page does not know is read as failed (see lineOf), so a newer studio cannot break the line.
 */
export type DeliveryState = 'waiting' | 'sending' | 'delivered' | 'held' | 'failed' | 'notConfirmed'

export interface CreativeDelivery {
  /** The creative's key: product/format/locale. */
  key: string
  state: DeliveryState
  /** The studio's own sentence for a creative that is held, failed or not confirmed. Absent when it has none. */
  reason?: string
  /** Where it went, as recorded when it was sent. */
  host?: string
  /** The webhook's receipt for a delivered creative. */
  receipt?: string
  at?: string
}

/** What the page reads of one export's delivery. */
export interface DeliveryView {
  /** A webhook is set now. */
  configured: boolean
  /** The webhook set now; absent when none is. */
  host?: string
  /** A delivery job of this export that is queued or running; absent when none is. */
  jobId?: string
  /** In the export's order. */
  creatives: CreativeDelivery[]
  summary: DeliveryState
}

export const getDeliverySettings = (o?: RequestOptions) =>
  request<DeliverySettingsView>('GET', '/api/settings/delivery', undefined, o)

/** Sends the typed address and key as the JSON body of one PUT. The address of the request holds neither. */
export const saveDelivery = (address: string, key: string, o?: RequestOptions) =>
  request<DeliverySettingsView>('PUT', '/api/settings/delivery', { address, key }, o)

export const removeDelivery = (o?: RequestOptions) =>
  request<DeliverySettingsView>('DELETE', '/api/settings/delivery', undefined, o)

/** Posts one export.finished message for a test campaign to the saved webhook. Nothing is sent in the request. */
export const testDelivery = (o?: RequestOptions) =>
  request<WebhookTestView>('POST', '/api/settings/delivery/test', undefined, o)

const exportDeliveryPath = (campaignId: string, exportId: string) =>
  '/api/campaigns/' + seg(campaignId) + '/exports/' + seg(exportId) + '/delivery'

export const getDelivery = (campaignId: string, exportId: string, o?: RequestOptions) =>
  request<DeliveryView>('GET', exportDeliveryPath(campaignId, exportId), undefined, o)

/**
 * 202: the delivery job's id. Without `confirmed` no body is sent, and the studio starts only when nothing may already have been filed:
 * otherwise it answers 409 confirm_needed (see isConfirmNeeded) and posts nothing. With `confirmed` the body is {"confirmed": true},
 * sent only after a person has been asked. The other refusals are 409 delivery_off, nothing_to_deliver, delivered_already,
 * delivery_running and delivery_record_unreadable, and 429 busy; the page shows the studio's sentence as it is.
 */
export const startDelivery = (campaignId: string, exportId: string, confirmed: boolean, o?: RequestOptions) =>
  request<JobStarted>('POST', exportDeliveryPath(campaignId, exportId), confirmed ? { confirmed: true } : undefined, o)

/** 409 confirm_needed: the page's picture was out of date, and something of the export may already be in the scenario. */
export const isConfirmNeeded = (e: unknown): boolean => isApiError(e) && e.status === 409 && e.code === 'confirm_needed'

/** 409 delivery_record_unreadable: the record of this export's delivery cannot be read, so nothing was sent. */
export const isRecordUnreadable = (e: unknown): boolean =>
  isApiError(e) && e.status === 409 && e.code === 'delivery_record_unreadable'
