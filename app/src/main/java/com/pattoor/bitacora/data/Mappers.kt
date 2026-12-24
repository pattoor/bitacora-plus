package com.pattoor.bitacora.data

import com.pattoor.bitacora.domain.Asset
import com.pattoor.bitacora.domain.AssetState
import com.pattoor.bitacora.domain.AssetType
import com.pattoor.bitacora.domain.CaptureMode
import com.pattoor.bitacora.domain.CaptureState
import com.pattoor.bitacora.domain.Category
import com.pattoor.bitacora.domain.Record
import com.pattoor.bitacora.domain.TranscriptStatus
import com.pattoor.bitacora.domain.Uuids

internal fun RecordEntity.toDomain(): Record = Record(
    id = Uuids.parseCanonicalOrThrow(id),
    createdAt = createdAt,
    updatedAt = updatedAt,
    title = title,
    description = description,
    mode = CaptureMode.valueOf(mode),
    state = CaptureState.valueOf(state),
    transcript = transcript,
    transcriptProvider = transcriptProvider,
    transcriptStatus = TranscriptStatus.valueOf(transcriptStatus),
    favorite = favorite,
    categoryId = categoryId?.let(Uuids::parseCanonicalOrThrow),
    errorCode = errorCode
)

internal fun Record.toEntity(): RecordEntity = RecordEntity(
    id = Uuids.canonical(id),
    createdAt = createdAt,
    updatedAt = updatedAt,
    title = title,
    description = description,
    mode = mode.name,
    state = state.name,
    transcript = transcript,
    transcriptProvider = transcriptProvider,
    transcriptStatus = transcriptStatus.name,
    favorite = favorite,
    categoryId = categoryId?.let(Uuids::canonical),
    errorCode = errorCode
)

internal fun AssetEntity.toDomain(): Asset = Asset(
    id = Uuids.parseCanonicalOrThrow(id),
    recordId = Uuids.parseCanonicalOrThrow(recordId),
    type = AssetType.valueOf(type),
    relativePath = relativePath,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    sha256 = sha256,
    durationMs = durationMs,
    state = AssetState.valueOf(state)
)

internal fun Asset.toEntity(): AssetEntity = AssetEntity(
    id = Uuids.canonical(id),
    recordId = Uuids.canonical(recordId),
    type = type.name,
    relativePath = relativePath,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    sha256 = sha256,
    durationMs = durationMs,
    state = state.name
)

internal fun CategoryEntity.toDomain(): Category = Category(
    id = Uuids.parseCanonicalOrThrow(id),
    name = name,
    createdAt = createdAt,
    updatedAt = updatedAt
)

internal fun Category.toEntity(): CategoryEntity = CategoryEntity(
    id = Uuids.canonical(id),
    name = name,
    createdAt = createdAt,
    updatedAt = updatedAt
)
