package io.github.xesam.android.refactordemo.feed

import io.github.xesam.android.refactordemo.domain.feed3.FeedViewModel

class HomeFeedRepositoryV3(
    private val feedViewModel: FeedViewModel
) {
    fun loadTitle(): String {
        return "Repo -> ${feedViewModel.getFeedTitle()}"
    }
}
