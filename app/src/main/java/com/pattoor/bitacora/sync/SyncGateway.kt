package com.pattoor.bitacora.sync

import com.pattoor.bitacora.domain.Record

/**
 * Future synchronization boundary. Deliberately has no implementation in
 * v0.3; local storage remains authoritative.
 */
interface SyncGateway {
    suspend fun upload(record: Record): Result<Unit>
    suspend fun download(recordId: String): Result<Record?>
}

