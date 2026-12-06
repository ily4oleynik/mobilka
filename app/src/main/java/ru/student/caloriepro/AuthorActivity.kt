package ru.student.caloriepro

import android.os.Bundle
import ru.student.caloriepro.databinding.ActivityAuthorBinding

class AuthorActivity : BaseActivity() {
    private var _binding: ActivityAuthorBinding? = null
    private val binding get() = requireNotNull(_binding)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        _binding = ActivityAuthorBinding.inflate(layoutInflater)
        setup(binding.root, R.string.about)
        binding.authorText.text = getString(R.string.author_text, getString(R.string.author_name), getString(R.string.author_group), getString(R.string.author_supervisor))
        binding.back.setOnClickListener { finish() }
    }
    override fun onDestroy() { super.onDestroy(); _binding = null }
}
