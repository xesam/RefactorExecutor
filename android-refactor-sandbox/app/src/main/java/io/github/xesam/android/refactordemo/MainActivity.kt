package io.github.xesam.android.refactordemo

import android.os.Bundle
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.xesam.android.refactordemo.domain.feed3.FeedViewModel
import io.github.xesam.android.refactordemo.feed.HomeFeedRepositoryV3

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        val feedViewModel = FeedViewModel()
        val feedRepository = HomeFeedRepositoryV3(feedViewModel)
        val container = findViewById<FrameLayout>(R.id.content_container)
        layoutInflater.inflate(R.layout.fragment_home_feed, container, true)
        findViewById<TextView>(R.id.tv_feed_title).text = feedRepository.loadTitle()

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
    }
}
