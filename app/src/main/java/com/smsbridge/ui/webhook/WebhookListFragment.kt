package com.smsbridge.ui.webhook

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.smsbridge.R
import com.smsbridge.data.db.entity.WebhookEntity
import com.smsbridge.databinding.FragmentWebhookListBinding

class WebhookListFragment : Fragment() {

    private var _binding: FragmentWebhookListBinding? = null
    private val binding get() = _binding!!
    private val viewModel: WebhookListViewModel by viewModels()
    private lateinit var adapter: WebhookAdapter

    private val scanLauncher = registerForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (contents != null) {
            viewModel.import(contents)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentWebhookListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        adapter = WebhookAdapter(
            onEdit = { webhook ->
                findNavController().navigate(R.id.action_webhookList_to_webhookEdit, bundleOf("webhookId" to webhook.id))
            },
            onToggle = { webhook, enabled -> viewModel.toggleEnabled(webhook, enabled) },
            onDelete = { webhook -> confirmDelete(webhook) },
            onShare = { webhook -> viewModel.requestExport(webhook) }
        )
        binding.recyclerView.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@WebhookListFragment.adapter
        }
        binding.fabAdd.setOnClickListener {
            findNavController().navigate(R.id.action_webhookList_to_webhookEdit, bundleOf("webhookId" to -1L))
        }

        binding.toolbar.inflateMenu(R.menu.webhook_list_menu)
        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_scan_import) {
                launchScanner()
                true
            } else false
        }

        viewModel.webhooks.observe(viewLifecycleOwner) { list ->
            adapter.submitList(list)
            binding.emptyState.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        }

        viewModel.exportResult.observe(viewLifecycleOwner) { payload ->
            if (payload != null) {
                showQrDialog(payload.name, payload.json)
                viewModel.exportResult.value = null
            }
        }

        viewModel.importResult.observe(viewLifecycleOwner) { outcome ->
            when (outcome) {
                is WebhookListViewModel.ImportOutcome.Success ->
                    Toast.makeText(requireContext(), "Imported \"${outcome.name}\"", Toast.LENGTH_SHORT).show()
                is WebhookListViewModel.ImportOutcome.Error ->
                    Toast.makeText(requireContext(), "Import failed: ${outcome.message}", Toast.LENGTH_LONG).show()
                null -> {}
            }
            if (outcome != null) viewModel.importResult.value = null
        }
    }

    private fun launchScanner() {
        val options = ScanOptions()
            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt(getString(R.string.scan_prompt))
            .setBeepEnabled(false)
            .setOrientationLocked(false)
        scanLauncher.launch(options)
    }

    private fun showQrDialog(name: String, json: String) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_qr, null)
        dialogView.findViewById<TextView>(R.id.tv_qr_name).text = name
        val imageView = dialogView.findViewById<ImageView>(R.id.iv_qr)
        try {
            val bitmap = BarcodeEncoder().encodeBitmap(json, BarcodeFormat.QR_CODE, 600, 600)
            imageView.setImageBitmap(bitmap)
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Could not generate QR (config too large)", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(requireContext())
            .setView(dialogView)
            .setPositiveButton("Done", null)
            .show()
    }

    private fun confirmDelete(webhook: WebhookEntity) {
        AlertDialog.Builder(requireContext())
            .setTitle("Delete Webhook")
            .setMessage("Delete \"${webhook.name}\"? All its filters and headers will be removed.")
            .setPositiveButton("Delete") { _, _ -> viewModel.delete(webhook) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
