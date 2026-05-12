package com.example.coatracking.ui.delivery

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.example.coatracking.R
import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.repository.WorkOrderRepository
import com.example.coatracking.ui.scan.ScanSpkActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * Daftar SPK milik driver. Single-drop focus — filter `type=single_drop` di server.
 */
class DeliveryListActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var repo: WorkOrderRepository
    private lateinit var adapter: WorkOrderAdapter

    private lateinit var recycler: RecyclerView
    private lateinit var refresh: SwipeRefreshLayout
    private lateinit var progress: ProgressBar
    private lateinit var txtEmpty: TextView
    private lateinit var rootView: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_delivery_list)

        session = SessionManager(this)
        repo = WorkOrderRepository(session)

        rootView = findViewById(R.id.deliveryListRoot)
        recycler = findViewById(R.id.recyclerWorkOrders)
        refresh = findViewById(R.id.swipeRefresh)
        progress = findViewById(R.id.listProgress)
        txtEmpty = findViewById(R.id.txtListEmpty)

        adapter = WorkOrderAdapter { wo ->
            startActivity(
                Intent(this, DeliveryDetailActivity::class.java)
                    .putExtra(DeliveryDetailActivity.EXTRA_WORK_ORDER_ID, wo.id)
            )
        }
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        refresh.setOnRefreshListener { load(showProgress = false) }
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.btnScanOpen).setOnClickListener {
            startActivity(
                Intent(this, ScanSpkActivity::class.java)
                    .putExtra(ScanSpkActivity.EXTRA_MODE, ScanSpkActivity.MODE_OPEN)
            )
        }
    }

    override fun onResume() {
        super.onResume()
        load(showProgress = true)
    }

    private fun load(showProgress: Boolean) {
        if (showProgress) progress.isVisible = true
        lifecycleScope.launch {
            val result = repo.list()
            progress.isVisible = false
            refresh.isRefreshing = false
            when (result) {
                is Resource.Success -> {
                    adapter.submitList(result.data)
                    txtEmpty.isVisible = result.data.isEmpty()
                }
                is Resource.Error -> {
                    Snackbar.make(rootView, result.message, Snackbar.LENGTH_LONG).show()
                    txtEmpty.isVisible = adapter.itemCount == 0
                }
            }
        }
    }
}
