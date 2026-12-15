package com.smsbridge.ui.conversation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.smsbridge.R
import com.smsbridge.data.db.entity.MessageEntity
import com.smsbridge.databinding.FragmentConversationBinding
import com.smsbridge.util.SmsUtils

class ConversationFragment : Fragment() {

    private var _binding: FragmentConversationBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ConversationViewModel by viewModels()
    private lateinit var adapter: MessageAdapter

    /** Null while composing a new message; set once a recipient is known. */
    private var currentAddress: String? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentConversationBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        val layoutManager = LinearLayoutManager(requireContext()).apply { stackFromEnd = true }
        adapter = MessageAdapter(onLongClick = { message -> confirmDeleteMessage(message) })
        binding.recyclerView.apply {
            this.layoutManager = layoutManager
            adapter = this@ConversationFragment.adapter
        }

        viewModel.messages.observe(viewLifecycleOwner) { messages ->
            // Jump to the newest message only when one was added — not after a delete, which
            // would yank the list away from the spot the user was looking at.
            val grew = messages.size > adapter.itemCount
            adapter.submitList(messages) {
                if (grew && _binding != null) binding.recyclerView.scrollToPosition(messages.size - 1)
            }
        }

        val address = arguments?.getString("address")?.takeIf { it.isNotBlank() }
        if (address != null) {
            enterConversation(address)
        } else {
            // Compose mode: reveal the recipient field and wait for a number on send.
            binding.etRecipient.visibility = View.VISIBLE
            binding.toolbar.title = getString(R.string.new_message)
        }

        binding.btnSend.setOnClickListener { onSendTapped() }
    }

    private fun onSendTapped() {
        val recipient = currentAddress ?: binding.etRecipient.text.toString().trim().also {
            if (it.isBlank()) { binding.etRecipient.error = getString(R.string.recipient_required); return }
        }
        val text = binding.etMessage.text.toString().trim()
        if (text.isEmpty()) return

        viewModel.send(recipient, text)
        binding.etMessage.text?.clear()

        // First send of a new message: switch into that conversation.
        if (currentAddress == null) {
            binding.etRecipient.visibility = View.GONE
            enterConversation(recipient)
        }
    }

    private fun confirmDeleteMessage(message: MessageEntity) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.delete_message)
            .setMessage(message.body.take(200))
            .setPositiveButton(R.string.delete) { _, _ -> viewModel.deleteMessage(message.id) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun enterConversation(address: String) {
        currentAddress = address
        viewModel.setAddress(address)
        binding.toolbar.title = SmsUtils.getContactName(requireContext(), address)

        if (binding.toolbar.menu.findItem(R.id.action_delete_conversation) == null) {
            binding.toolbar.inflateMenu(R.menu.conversation_menu)
            binding.toolbar.setOnMenuItemClickListener { item ->
                if (item.itemId == R.id.action_delete_conversation) { confirmDelete(address); true } else false
            }
        }
    }

    private fun confirmDelete(address: String) {
        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.delete_conversation))
            .setMessage(R.string.delete_conversation_confirm)
            .setPositiveButton(R.string.delete) { _, _ ->
                viewModel.deleteConversation(address)
                findNavController().navigateUp()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
