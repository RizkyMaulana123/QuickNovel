package com.lagradost.quicknovel.ui.download

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView.CHOICE_MODE_SINGLE
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.widget.SearchView
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.fasterxml.jackson.annotation.JsonProperty
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import com.lagradost.quicknovel.BaseApplication.Companion.getKey
import com.lagradost.quicknovel.BaseApplication.Companion.setKey
import com.lagradost.quicknovel.DOWNLOAD_NORMAL_SORTING_METHOD
import com.lagradost.quicknovel.DOWNLOAD_SETTINGS
import com.lagradost.quicknovel.DOWNLOAD_SORTING_METHOD
import com.lagradost.quicknovel.DownloadState
import com.lagradost.quicknovel.R
import com.lagradost.quicknovel.databinding.FragmentDownloadsBinding
import com.lagradost.quicknovel.mvvm.observe
import com.lagradost.quicknovel.ui.img
import com.lagradost.quicknovel.util.UIHelper.colorFromAttribute
import com.lagradost.quicknovel.util.UIHelper.fixPaddingStatusbar

class DownloadFragment : Fragment() {
    private lateinit var viewModel: DownloadViewModel
    lateinit var binding: FragmentDownloadsBinding

    data class DownloadData(
        @JsonProperty("source") val source: String,
        @JsonProperty("name") val name: String,
        @JsonProperty("author") val author: String?,
        @JsonProperty("posterUrl") val posterUrl: String?,
        @JsonProperty("rating") val rating: Int?,
        @JsonProperty("peopleVoted") val peopleVoted: Int?,
        @JsonProperty("views") val views: Int?,
        @JsonProperty("synopsis") val synopsis: String?,
        @JsonProperty("tags") val tags: List<String>?,
        @JsonProperty("apiName") val apiName: String,
        @JsonProperty("lastUpdated") val lastUpdated: Long?,
        @JsonProperty("lastDownloaded") val lastDownloaded: Long?,
    )

    data class DownloadDataLoaded(
        val source: String,
        val name: String,
        val author: String?,
        val posterUrl: String?,
        val rating: Int?,
        val peopleVoted: Int?,
        val views: Int?,
        val synopsis: String?,
        val tags: List<String>?,
        val apiName: String,
        val downloadedCount: Long,
        val downloadedTotal: Long,
        val ETA: String,
        val state: DownloadState,
        val id: Int,
        val generating: Boolean,
        val lastUpdated: Long?,
        val lastDownloaded: Long?,
    ) {
        val image get() = img(posterUrl)
        override fun hashCode(): Int = id
    }

    data class SortingMethod(@StringRes val name: Int, val id: Int, val inverse: Int = id)

    private val sortingMethods = arrayOf(
        SortingMethod(R.string.default_sort, DEFAULT_SORT),
        SortingMethod(R.string.recently_sort, LAST_ACCES_SORT, REVERSE_LAST_ACCES_SORT),
        SortingMethod(R.string.recently_updated_sort, LAST_UPDATED_SORT, REVERSE_LAST_UPDATED_SORT),
        SortingMethod(R.string.alpha_sort, ALPHA_SORT, REVERSE_ALPHA_SORT),
        SortingMethod(R.string.download_sort, DOWNLOADSIZE_SORT, REVERSE_DOWNLOADSIZE_SORT),
        SortingMethod(R.string.download_perc, DOWNLOADPRECENTAGE_SORT, REVERSE_DOWNLOADPRECENTAGE_SORT),
    )

    private val normalSortingMethods = arrayOf(
        SortingMethod(R.string.default_sort, DEFAULT_SORT),
        SortingMethod(R.string.recently_sort, LAST_ACCES_SORT, REVERSE_LAST_ACCES_SORT),
        SortingMethod(R.string.alpha_sort, ALPHA_SORT, REVERSE_ALPHA_SORT),
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        viewModel = ViewModelProvider(activity ?: this)[DownloadViewModel::class.java]
        binding = FragmentDownloadsBinding.inflate(inflater)
        return binding.root
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun setupGridView() {
        (binding.viewpager.adapter as? ViewpagerAdapter)?.notifyDataSetChanged()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        setupGridView()
    }

    val isOnDownloads get() = viewModel.currentTab.value == 0

    lateinit var searchExitIcon: ImageView
    lateinit var searchMagIcon: ImageView

    @SuppressLint("ClickableViewAccessibility")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewModel.loadAllData(true)
        activity?.fixPaddingStatusbar(binding.downloadRoot)

        searchExitIcon =
            binding.downloadSearch.findViewById(androidx.appcompat.R.id.search_close_btn)
        searchMagIcon =
            binding.downloadSearch.findViewById(androidx.appcompat.R.id.search_mag_icon)

        searchMagIcon.scaleX = 0.65f
        searchMagIcon.scaleY = 0.65f

        // ============================================================
        // ⭐ FIX SEARCHVIEW WARNA HITAM (TIDAK MERUBAH FUNGSI)
        // ============================================================

        val searchView = binding.downloadSearch

        // hilangkan background hitam pada search_plate
        val plate = searchView.findViewById<View>(
            androidx.appcompat.R.id.search_plate
        )
        plate?.setBackgroundColor(Color.TRANSPARENT)
        plate?.background = null

        // hilangkan background hitam pada submit area
        val submitArea = searchView.findViewById<View>(
            androidx.appcompat.R.id.submit_area
        )
        submitArea?.setBackgroundColor(Color.TRANSPARENT)
        submitArea?.background = null

        // warna teks
        val searchText = searchView.findViewById<TextView>(
            androidx.appcompat.R.id.search_src_text
        )
        searchText?.setTextColor(Color.BLACK)
        searchText?.setHintTextColor(Color.GRAY)

        // warna icon search
        searchMagIcon.setColorFilter(Color.DKGRAY)

        // warna icon close
        searchExitIcon.setColorFilter(Color.DKGRAY)
        // ============================================================


        binding.downloadSearch.setOnQueryTextListener(object :
            SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String): Boolean {
                viewModel.search(query)
                return true
            }

            override fun onQueryTextChange(newText: String): Boolean {
                viewModel.search(newText)
                return true
            }
        })

        val adapter =
            ViewpagerAdapter(viewModel, this) { isScrollingDown ->
                if (isScrollingDown) binding.downloadFab.shrink()
                else binding.downloadFab.extend()
            }

        observe(viewModel.pages) { pages ->
            adapter.submitList(pages)
            viewModel.currentTab.value?.let {
                if (it != binding.viewpager.currentItem)
                    binding.viewpager.setCurrentItem(it, false)
            }
        }

        binding.viewpager.adapter = adapter

        binding.bookmarkTabs.apply {
            val tabs = mutableListOf(R.string.tab_downloads)
            for (read in viewModel.readList) tabs.add(read.stringRes)

            TabLayoutMediator(this, binding.viewpager) { tab, position ->
                tab.setId(tabs[position]).setText(tabs[position])
            }.attach()

            addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab?) {
                    binding.swipeContainer.isEnabled =
                        binding.bookmarkTabs.selectedTabPosition == 0
                    viewModel.switchPage(binding.bookmarkTabs.selectedTabPosition)
                }

                override fun onTabUnselected(tab: TabLayout.Tab?) {}
                override fun onTabReselected(tab: TabLayout.Tab?) {}
            })
        }

        binding.downloadFab.setOnClickListener {
            val bottomSheetDialog = BottomSheetDialog(requireContext())
            bottomSheetDialog.setContentView(R.layout.sort_bottom_sheet)
            val res = bottomSheetDialog.findViewById<ListView>(R.id.sort_click)!!

            val (sorting, key) =
                if (isOnDownloads) sortingMethods to DOWNLOAD_SORTING_METHOD
                else normalSortingMethods to DOWNLOAD_NORMAL_SORTING_METHOD

            val current =
                getKey<Int>(DOWNLOAD_SETTINGS, key) ?: DEFAULT_SORT

            val index =
                sorting.indexOfFirst { t -> t.id == current || t.inverse == current }

            val layout = when (
                sorting.getOrNull(index)?.let { item ->
                    if (item.id == item.inverse) null else item.id == current
                }
            ) {
                true -> R.layout.sort_bottom_single_choice_down
                false -> R.layout.sort_bottom_single_choice_up
                null -> R.layout.sort_bottom_single_choice
            }

            val arrayAdapter =
                ArrayAdapter<String>(binding.downloadFab.context, layout)

            res.choiceMode = CHOICE_MODE_SINGLE
            arrayAdapter.addAll(ArrayList(sorting.map { t -> getString(t.name) }))
            res.adapter = arrayAdapter
            res.setItemChecked(index, true)

            res.setOnItemClickListener { _, _, position, _ ->
                val selected = sorting[position]
                val sel =
                    if (current == selected.id) selected.inverse
                    else selected.id

                setKey(DOWNLOAD_SETTINGS, key, sel)
                viewModel.resortAllData()
                bottomSheetDialog.dismiss()
            }

            bottomSheetDialog.show()
        }

        binding.swipeContainer.apply {
            setColorSchemeColors(context.colorFromAttribute(R.attr.colorPrimary))
            setProgressBackgroundColorSchemeColor(
                context.colorFromAttribute(R.attr.primaryGrayBackground)
            )

            setOnRefreshListener {
                viewModel.refresh()
                isRefreshing = false
            }
        }

        binding.viewpager.registerOnPageChangeCallback(object :
            ViewPager2.OnPageChangeCallback() {
            override fun onPageScrollStateChanged(state: Int) {
                super.onPageScrollStateChanged(state)
                binding.swipeContainer.isEnabled =
                    isOnDownloads && state == ViewPager2.SCROLL_STATE_IDLE
            }
        })

        setupGridView()
    }
}
