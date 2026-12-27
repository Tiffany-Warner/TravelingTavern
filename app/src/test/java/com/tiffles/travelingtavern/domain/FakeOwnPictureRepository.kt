package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.pictures.OwnPicture
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureResult
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureWish
import com.tiffles.travelingtavern.domain.repository.OwnPictureRepository
import kotlinx.coroutines.CompletableDeferred

/** In-memory [OwnPictureRepository] for tests: each [make] ends with the next of [answers]. */
class FakeOwnPictureRepository : OwnPictureRepository {
    val asked = mutableListOf<OwnPictureWish>()
    val answers = mutableListOf<CompletableDeferred<OwnPictureResult>>()
    val stopped = mutableListOf<String>()
    var wasAsked = true
    var file: String? = "file:///cache/a.jpg"

    override suspend fun make(id: String, wish: OwnPictureWish): OwnPictureResult {
        asked += wish
        return CompletableDeferred<OwnPictureResult>().also { answers += it }.await()
    }

    override suspend fun stop(id: String): Boolean {
        stopped += id
        return wasAsked
    }

    override suspend fun asFile(picture: OwnPicture): String? = file
}
