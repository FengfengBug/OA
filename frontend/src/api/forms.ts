import { apiRequest } from './http'
import type { FormSchema } from '@/components/dynamic-form/types'

export type FormDefinitionStatus = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED'

export interface PageResult<T> {
  total: number
  page: number
  size: number
  records: T[]
}

export interface FormDefinitionSummary {
  id: number
  formKey: string
  formName: string
  description: string | null
  version: number
  status: FormDefinitionStatus
  fieldCount: number
  publishedAt: string | null
  createdBy: number
  createdAt: string
  updatedAt: string
}

export interface FormDefinitionDetail {
  id: number
  formKey: string
  formName: string
  description: string | null
  version: number
  status: FormDefinitionStatus
  schema: Record<string, unknown>
  fieldCount: number
  publishedAt: string | null
  createdBy: number
  updatedBy: number | null
  createdAt: string
  updatedAt: string
}

export interface FormDefinitionQuery {
  page?: number
  size?: number
  formKey?: string
  formName?: string
  status?: FormDefinitionStatus
}

export interface CreateFormDefinitionPayload {
  formKey: string
  formName: string
  description?: string
  schema: FormSchema | Record<string, unknown>
}

export function listFormDefinitionsApi(query: FormDefinitionQuery = {}): Promise<PageResult<FormDefinitionSummary>> {
  const params = new URLSearchParams()
  if (query.page !== undefined) params.set('page', String(query.page))
  if (query.size !== undefined) params.set('size', String(query.size))
  if (query.formKey?.trim()) params.set('formKey', query.formKey.trim())
  if (query.formName?.trim()) params.set('formName', query.formName.trim())
  if (query.status) params.set('status', query.status)
  const search = params.toString()
  return apiRequest<PageResult<FormDefinitionSummary>>(
    `/forms/definitions${search ? `?${search}` : ''}`,
  )
}

export function getFormDefinitionApi(id: number): Promise<FormDefinitionDetail> {
  return apiRequest<FormDefinitionDetail>(`/forms/definitions/${id}`)
}

export function getPublishedFormDefinitionApi(formKey: string): Promise<FormDefinitionDetail> {
  return apiRequest<FormDefinitionDetail>(
    `/forms/definitions/published/${encodeURIComponent(formKey.trim())}`,
  )
}

export function createFormDefinitionDraftApi(
  payload: CreateFormDefinitionPayload,
): Promise<FormDefinitionDetail> {
  return apiRequest<FormDefinitionDetail>('/forms/definitions', {
    method: 'POST',
    body: payload,
  })
}

export function publishFormDefinitionApi(id: number): Promise<FormDefinitionDetail> {
  return apiRequest<FormDefinitionDetail>(`/forms/definitions/${id}/publish`, {
    method: 'POST',
  })
}