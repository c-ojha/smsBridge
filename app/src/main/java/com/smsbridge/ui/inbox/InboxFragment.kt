package com.smsbridge.ui.inbox

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.smsbridge.R
import com.smsbridge.data.db.entity.MessageEntity
import com.smsbridge.databinding.FragmentInboxBinding
import com.smsbridge.util.SmsUtils

class InboxFragment : Fragment() {

    private var _binding: FragmentInboxBinding? = null
    private val binding get() = _binding!!
    private val viewModel: InboxViewModel by viewModels()
    private lateinit var adapter: ConversationAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentInboxBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        adapter = ConversationAdapter(
            onClick = { message ->
                findNavController().navigate(
                    R.id.action_inbox_to_conversation,
                    bundleOf("address" to message.address)
                )
            },
            onLongClick = { message -> confirmDeleteConversation(message) }
        )
        binding.recyclerView.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@InboxFragment.adapter
        }
        binding.fabCompose.setOnClickListener {
            findNavController().navigate(R.id.action_inbox_to_compose)
        }

        binding.toolbar.inflateMenu(R.menu.inbox_menu)
        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_delete_all) { confirmDeleteAll(); true } else false
        }

        viewModel.threads.observe(viewLifecycleOwner) { threads ->
            adapter.submitList(threads)
            binding.emptyState.visibility = if (threads.isEmpty()) View.VISIBLE else View.GONE
            binding.toolbar.menu.findItem(R.id.action_delete_all)?.isVisible = threads.isNotEmpty()
        }
    }

    private fun confirmDeleteConversation(message: MessageEntity) {
        val name = SmsUtils.getContactName(requireContext(), message.address)
        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.delete_conversation))
            .setMessage("$name\n\n${getString(R.string.delete_conversation_confirm)}")
            .setPositiveButton(R.string.delete) { _, _ -> viewModel.deleteConversation(message.address) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmDeleteAll() {
        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.delete_all))
            .setMessage(R.string.delete_all_confirm)
            .setPositiveButton(R.string.delete) { _, _ -> viewModel.deleteAll() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
