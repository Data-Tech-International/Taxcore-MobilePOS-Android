package online.taxcore.pos.ui.invoice

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import com.afollestad.materialdialogs.LayoutMode
import com.afollestad.materialdialogs.MaterialDialog
import com.afollestad.materialdialogs.WhichButton
import com.afollestad.materialdialogs.actions.setActionButtonEnabled
import com.afollestad.materialdialogs.bottomsheets.BottomSheet
import com.afollestad.materialdialogs.customview.customView
import com.afollestad.materialdialogs.customview.getCustomView
import com.afollestad.materialdialogs.datetime.datePicker
import com.afollestad.materialdialogs.datetime.dateTimePicker
import com.afollestad.materialdialogs.list.customListAdapter
import com.afollestad.materialdialogs.list.listItemsSingleChoice
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import com.karumi.dexter.Dexter
import com.karumi.dexter.PermissionToken
import com.karumi.dexter.listener.PermissionDeniedResponse
import com.karumi.dexter.listener.PermissionGrantedResponse
import com.karumi.dexter.listener.PermissionRequest
import com.karumi.dexter.listener.single.PermissionListener
import com.vicpin.krealmextensions.queryAll
import com.vicpin.krealmextensions.queryFirst
import dagger.android.support.AndroidSupportInjection
import online.taxcore.pos.AppSession
import online.taxcore.pos.BuildConfig
import online.taxcore.pos.R
import online.taxcore.pos.data.PrefService
import online.taxcore.pos.data.api.APIClient
import online.taxcore.pos.data.api.ApiService
import online.taxcore.pos.data.api.ApiServiceESDC
import online.taxcore.pos.data.api.handleCertificates.CertAuthority
import online.taxcore.pos.data.local.CertManager
import online.taxcore.pos.data.local.InvoiceManager
import online.taxcore.pos.data.local.JournalManager
import online.taxcore.pos.data.local.TaxesManager
import online.taxcore.pos.data.models.ErrorResponse
import online.taxcore.pos.data.models.InvoiceResponse
import online.taxcore.pos.data.models.Item
import online.taxcore.pos.data.models.ItemV4
import online.taxcore.pos.data.models.SignJournalData
import online.taxcore.pos.data.params.InvoiceRequest
import online.taxcore.pos.data.params.InvoiceRequestV4
import online.taxcore.pos.data.params.PaymentItem
import online.taxcore.pos.data.params.PaymentItemV4
import online.taxcore.pos.data.realm.Cashier
import online.taxcore.pos.data.realm.Journal
import online.taxcore.pos.databinding.DialogLoadingBinding
import online.taxcore.pos.databinding.DialogPacLayoutBinding
import online.taxcore.pos.databinding.DialogPinLayoutBinding
import online.taxcore.pos.databinding.DialogSearchableItemsBinding
import online.taxcore.pos.databinding.InvoiceFragmentBinding
import online.taxcore.pos.enums.DocumentFunction
import online.taxcore.pos.enums.InvoiceCategory
import online.taxcore.pos.enums.InvoiceOption
import online.taxcore.pos.enums.InvoiceOption.CATEGORY
import online.taxcore.pos.enums.InvoiceOption.INVOICE
import online.taxcore.pos.enums.InvoiceOption.PAYMENT
import online.taxcore.pos.enums.InvoiceOption.TRANSACTION
import online.taxcore.pos.enums.InvoiceType
import online.taxcore.pos.enums.InvoiceType.COPY
import online.taxcore.pos.enums.InvoiceType.NORMAL
import online.taxcore.pos.enums.InvoiceType.PROFORMA
import online.taxcore.pos.enums.InvoiceType.TRAINING
import online.taxcore.pos.enums.PaymentType
import online.taxcore.pos.enums.PaymentType.CARD
import online.taxcore.pos.enums.PaymentType.CASH
import online.taxcore.pos.enums.PaymentType.CHECK
import online.taxcore.pos.enums.PaymentType.MOBILE_MONEY
import online.taxcore.pos.enums.PaymentType.OTHER
import online.taxcore.pos.enums.PaymentType.VOUCHER
import online.taxcore.pos.enums.PaymentType.WIRE_TRANSFER
import online.taxcore.pos.enums.ProtocolVersion
import online.taxcore.pos.enums.TransactionType
import online.taxcore.pos.enums.TransactionType.REFUND
import online.taxcore.pos.enums.TransactionType.SALE
import online.taxcore.pos.extensions.baseActivity
import online.taxcore.pos.extensions.contains
import online.taxcore.pos.extensions.md5
import online.taxcore.pos.extensions.onTextChanged
import online.taxcore.pos.extensions.roundLocalized
import online.taxcore.pos.extensions.roundingToDecimal
import online.taxcore.pos.extensions.stringOrNull
import online.taxcore.pos.extensions.visible
import online.taxcore.pos.helpers.AlertDialogHelper
import online.taxcore.pos.helpers.SdcErrorHelper
import online.taxcore.pos.ui.catalog.ItemDetailActivity
import online.taxcore.pos.utils.SdcDateTime
import online.taxcore.pos.utils.TCUtil
import online.taxcore.pos.utils.TaxExcludedCalculator
import online.taxcore.pos.utils.longToast
import online.taxcore.pos.utils.runAsync
import online.taxcore.pos.utils.runOnUiThread
import online.taxcore.pos.utils.toast
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.IOException
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import online.taxcore.pos.data.realm.Item as ItemModel

class InvoiceFragment : Fragment(), OnInvoiceOptionResult {

    private var _binding: InvoiceFragmentBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var prefService: PrefService

    private lateinit var currency: String
    private val invoiceRefRegex = Regex("^[0-9a-zA-Z]{8}-[0-9a-zA-Z]{8}-[0-9]+$")

    private var invoiceAdapter: InvoiceAdapter? = null
    private var favoritesAdapter: FavoriteItemsAdapter? = null
    private var selectableItemsAdapter: SelectableItemsAdapter? = null

    private var invoiceSumAmount = 0.0

    private var isNewInvoiceTypeCopy = false
    private var isNewTransactionTypeRefund = false

    private var invoiceActionType: String = "normal"
    private var invoiceNumber: String = ""

    private var protocolVersion = ProtocolVersion.V3
    private var dateOfSupply: String? = null
    private var paymentDueDate: String? = null
    private var documentFunction: DocumentFunction? = null

    // A sign request or signed-invoice lookup is in flight
    private var isSignInProgress = false

    // Signed while the state was saved, shown on resume with its fragment type
    private var unshownReceipt: Pair<InvoiceResponse, String>? = null

    companion object {
        const val DATA_CACHE_INTERVAL = 15.0 // minutes

        const val SCAN_BARCODE_REQUEST = 100
        const val BARCODE_EAN_EXTRA: String = "BARCODE_EAN_EXTRA"

        const val NEW_INVOICE_REQUEST = 200
        const val INVOICE_ID_EXTRA: String = "INVOICE_ID_EXTRA"

        private val statusCodeRegex = Regex("^[0-9]{4}$")

        private val knownCategoryTypes = setOf(
            TaxExcludedCalculator.TAX_ON_NET,
            TaxExcludedCalculator.TAX_ON_TOTAL,
            TaxExcludedCalculator.AMOUNT_PER_QUANTITY
        )
    }

    override fun onAttach(context: Context) {
        AndroidSupportInjection.inject(this)
        super.onAttach(context)
    }

    override fun onStart() {
        super.onStart()
        setHasOptionsMenu(true)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = InvoiceFragmentBinding.inflate(inflater, container, false)
        return binding.root
    }


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val isVSDCSelected = prefService.useVSDCServer()
        val esdcCountry = prefService.loadCertCountry()

        val certOid = prefService.loadTinOid()
        currency =
            if (isVSDCSelected) TCUtil.getCurrency(certOid) else TCUtil.getCurrencyBy(esdcCountry)

        protocolVersion = prefService.loadProtocolVersion()

        initInitial()

        arguments?.getString("invoiceType")?.let {
            invoiceActionType = it
        }

        arguments?.getString("invoiceNumber")?.let {
            invoiceNumber = it
            populateWithInvoiceData(it)
            setInputFields()
        }

        initInvoiceItems()

        setupClickListeners()
        setOnInputChangeListeners()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode != Activity.RESULT_OK) return

        when (requestCode) {
            NEW_INVOICE_REQUEST -> {
                val invoiceId = data?.getStringExtra(INVOICE_ID_EXTRA).orEmpty()

                if (invoiceId.isEmpty()) {
                    return
                }

                val item = ItemModel().queryFirst { equalTo("uuid", invoiceId) }
                addItemToInvoice(item)
            }

            SCAN_BARCODE_REQUEST -> {
                val barcode = data?.getStringExtra(BARCODE_EAN_EXTRA).orEmpty()

                val item = ItemModel().queryFirst { equalTo("barcode", barcode) }

                if (item != null) {
                    addItemToInvoice(item)
                } else {
                    val intent = Intent(context, ItemDetailActivity::class.java)
                    intent.putExtra(BARCODE_EAN_EXTRA, barcode)
                    @Suppress("DEPRECATION")
                    startActivityForResult(intent, NEW_INVOICE_REQUEST)
                }

            }
        }
    }

    override fun onResume() {
        super.onResume()

        updateUI()

        // The protocol version may have changed in settings while this screen was in the back stack
        if (isSignInProgress.not()) {
            val currentProtocolVersion = prefService.loadProtocolVersion()
            if (currentProtocolVersion != protocolVersion) {
                protocolVersion = currentProtocolVersion
                binding.invoiceCategoryLayout.visible = protocolVersion == ProtocolVersion.V4
                binding.invoiceV4FieldsToggle.visible = protocolVersion == ProtocolVersion.V4
                resetV4Fields()
                validateInvoice()
            }
        }

        unshownReceipt?.let { (signedInvoice, fragmentType) ->
            unshownReceipt = null
            showReceipt(signedInvoice, fragmentType)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun isCacheStale(milliseconds: Long): Boolean {
        val cacheTime = TimeUnit.MILLISECONDS.toMinutes(milliseconds)
        val cacheTimeFromNow = TimeUnit.MILLISECONDS.toMinutes(Date().time) - cacheTime

        return cacheTimeFromNow > DATA_CACHE_INTERVAL
    }

    private fun addItemToInvoice(item: ItemModel?) {
        item?.let {
            if (it.isFavorite) {
                favoritesAdapter?.addNewItem(it)
            }
            invoiceAdapter?.addNewItem(it)
            selectableItemsAdapter?.addNewItem(it)
        }
    }

    private fun initInitial() {
        binding.invoiceTypeSelect.tag = NORMAL.value
        binding.invoiceTypeSelect.text = getString(R.string.normal)

        binding.invoiceTransactionTypeSelect.tag = SALE.value
        binding.invoiceTransactionTypeSelect.text = getString(R.string.sale)

        binding.invoicePaymentSelect.tag = CASH.value
        binding.invoicePaymentSelect.text = getString(R.string.cash)

        binding.invoiceCategorySelect.tag = InvoiceCategory.B2C.value
        binding.invoiceCategorySelect.text = getString(R.string.invoice_category_b2c)
        binding.invoiceCategoryLayout.visible = protocolVersion == ProtocolVersion.V4
        binding.invoiceV4FieldsToggle.visible = protocolVersion == ProtocolVersion.V4

        resetV4Fields()
    }

    private fun resetV4Fields() {
        dateOfSupply = null
        binding.invoiceDateOfSupplySelect.text = ""

        paymentDueDate = null
        binding.invoicePaymentDueDateSelect.text = ""

        binding.invoiceBuyerNameInput.setText("")
        binding.invoiceBuyerAddressInput.setText("")
        binding.invoiceSellerBankAccountInput.setText("")
        binding.invoiceNoteInput.setText("")
        binding.invoiceProjectNameInput.setText("")
        binding.invoiceCreditNoteExplanationInput.setText("")
        binding.invoiceDebitNoteExplanationInput.setText("")

        binding.invoiceV4FieldsLayout.visible = false

        setDocumentFunction(null)
    }

    private fun setDocumentFunction(function: DocumentFunction?) {
        documentFunction = function

        binding.invoiceDocumentFunctionSelect.text =
            function?.value ?: getString(R.string.document_function_none)
        binding.invoiceCreditNoteExplanationLayout.visible = function == DocumentFunction.CREDIT_NOTE
        binding.invoiceDebitNoteExplanationLayout.visible = function == DocumentFunction.DEBIT_NOTE

        validateInvoice()
    }

    private fun setupClickListeners() {

        binding.invoiceAddItemButton.setOnClickListener {
            showSearchableItemsBottomSheet()
        }

        binding.invoiceCreateItemButton.setOnClickListener {
            val intent = Intent(context, ItemDetailActivity::class.java)
            @Suppress("DEPRECATION")
            startActivityForResult(intent, NEW_INVOICE_REQUEST)
        }

        binding.invoiceScanItemButton.setOnClickListener {
            startScanActivity()
        }

        binding.invoiceResetButton.setOnClickListener {
            showConfirmResetDialog()
        }

        binding.invoiceFinishButton.setOnClickListener {
            signInvoiceListener()
        }

        binding.invoiceTypeSelect.setOnClickListener {
            showBottomDialog(INVOICE)
        }

        binding.invoiceTransactionTypeSelect.setOnClickListener {
            showBottomDialog(TRANSACTION)
        }

        binding.invoicePaymentSelect.setOnClickListener {
            showBottomDialog(PAYMENT)
        }

        binding.invoiceCategorySelect.setOnClickListener {
            showBottomDialog(CATEGORY)
        }

        binding.invoiceV4FieldsToggle.setOnClickListener {
            binding.invoiceV4FieldsLayout.visible = binding.invoiceV4FieldsLayout.visible.not()
        }

        binding.invoiceDateOfSupplySelect.setOnClickListener {
            showDatePicker { date ->
                dateOfSupply = date
                binding.invoiceDateOfSupplySelect.text = date.orEmpty()
                validateInvoice()
            }
        }

        binding.invoicePaymentDueDateSelect.setOnClickListener {
            showDatePicker { date ->
                paymentDueDate = date
                binding.invoicePaymentDueDateSelect.text = date.orEmpty()
            }
        }

        binding.invoiceDocumentFunctionSelect.setOnClickListener {
            showDocumentFunctionDialog()
        }

        binding.invoiceRefTimeButton.setOnClickListener {
            showDateTimePicker()
        }

    }

    private fun setOnInputChangeListeners() {

        binding.invoiceRefNumberInput.onTextChanged { refInputText ->

            binding.invoiceRefDTLayout.visible = refInputText.isNotEmpty() and isRefInputValid()

            validateInvoice()

            if (isRefInputRequired()) {

                val isRefErrorEnabled = when {
                    refInputText.isEmpty() -> {
                        binding.invoiceRefNumberLayout.error = getString(R.string.error_ref_doc_required)
                        true
                    }

                    refInputText.isNotEmpty() and !refInputText.matches(invoiceRefRegex) -> {
                        binding.invoiceRefNumberLayout.error =
                            getString(R.string.error_invalid_ref_doc_format)
                        true
                    }

                    else -> false
                }

                binding.invoiceRefNumberLayout.isErrorEnabled = isRefErrorEnabled

                return@onTextChanged
            }

            // Error enabled when
            binding.invoiceRefNumberLayout.isErrorEnabled = when {
                isRefInputValid() -> false
                refInputText.isEmpty() -> false
                else -> {
                    binding.invoiceRefNumberLayout.error = getString(R.string.error_invalid_ref_doc_format)
                    true
                }
            }
        }

        binding.invoiceBuyerTinInput.onTextChanged {
            binding.invoiceBuyerCostCenterLayout.visible = it.isNotEmpty()
            validateInvoice()
        }
    }

    private fun updateUI() {
        val isListEmpty = invoiceAdapter?.getInvoiceItems().isNullOrEmpty()

        binding.invoiceNoItems.visible = isListEmpty
        binding.invoiceResetButton.visible = isListEmpty.not() and (invoiceActionType == "normal")

        updateSum()
    }

    private fun populateWithInvoiceData(invoiceNumber: String) {

        val invoiceData = Journal().queryFirst { equalTo("invoiceNumber", invoiceNumber) }

        invoiceData?.let { journal ->
            val restoredItems = Gson().fromJson<List<ItemModel>>(
                journal.invoiceItemsData,
                object : TypeToken<List<ItemModel>>() {}.type
            )

            InvoiceManager.selectedItems = restoredItems.toMutableList()

            invoiceAdapter?.notifyDataSetChanged()

            binding.invoiceRefNumberInput.setText(journal.invoiceNumber)
            binding.invoiceBuyerTinInput.setText(journal.buyerTin)

            binding.invoiceBuyerCostCenterInput.setText(journal.buyerCostCenter)
            binding.invoiceBuyerCostCenterLayout.visible =
                journal.buyerCostCenter.isNotEmpty() or journal.buyerTin.isNotEmpty()

            binding.invoiceTransactionTypeSelect.tag = journal.transactionType
            binding.invoiceTransactionTypeSelect.text = findTransactionTypeName(journal.transactionType)

            binding.invoiceRefTimeButton.text = formatDate(journal.date)

            binding.invoiceTypeSelect.tag = journal.invoiceType
            binding.invoiceTypeSelect.text = findInvoiceTypeName(journal.invoiceType)

            binding.invoicePaymentSelect.tag = journal.paymentType
            binding.invoicePaymentSelect.text = findPaymentTypeName(journal.paymentType)
        }
    }

    private fun setInputFields() {
        when (invoiceActionType) {
            "copy" -> {
                binding.invoiceActionsLayout.visible = false
                binding.invoiceFavoritesRecycler.visible = false
                binding.invoiceResetButton.visible = false

                binding.invoiceRefNumberInput.isEnabled = false
                binding.invoiceBuyerTinInput.isEnabled = false
                binding.invoiceBuyerCostCenterInput.isEnabled = false

                binding.invoiceRefDTLayout.visible = true
                binding.invoiceRefTimeButton.isEnabled = false
                binding.invoiceRefDTLabel.visibility = View.VISIBLE

                binding.invoiceTypeSelect.tag = COPY.value
                binding.invoiceTypeSelect.text = getString(R.string.invoice_copy)
                binding.invoiceTypeSelect.isEnabled = false

                binding.invoiceTransactionTypeSelect.isEnabled = false

                binding.invoicePaymentSelect.isEnabled = false
            }

            "refund" -> {
                binding.invoiceActionsLayout.visible = false
                binding.invoiceFavoritesRecycler.visible = false
                binding.invoiceResetButton.visible = false

                binding.invoiceRefNumberInput.isEnabled = false
                binding.invoiceRefTimeButton.isEnabled = false
                binding.invoiceRefDTLayout.visible = true
                binding.invoiceRefDTLabel.visibility = View.VISIBLE

                binding.invoiceTransactionTypeSelect.tag = REFUND.value
                binding.invoiceTransactionTypeSelect.text = getString(R.string.invoice_refund)
                binding.invoiceTransactionTypeSelect.isEnabled = false

                binding.invoiceTypeSelect.isEnabled = false
            }
        }
    }

    private fun initInvoiceItems() {
        val catalogItems = ItemModel().queryAll().reversed().toMutableList()
        val favoriteItems = catalogItems.filter { it.isFavorite }

        setupInvoiceItemsList()
        setupFavoritesList(favoriteItems)
        setupSelectableItemsList(catalogItems)
    }

    private fun setupInvoiceItemsList() {
        val taxLabels = TaxesManager.getAllTaxes().map { it.code }
        invoiceAdapter = InvoiceAdapter(
            invoiceType = invoiceActionType,
            validTaxes = taxLabels,
            onItemRemoved = {
                favoritesAdapter?.removeSelection(it)
                selectableItemsAdapter?.removeSelection(it)
                updateUI()
            },
            onItemUpdated = {
                updateSum()
            }
        )

        invoiceAdapter?.setData(InvoiceManager.selectedItems)

        binding.invoiceItemsRecycler.adapter = invoiceAdapter

    }

    private fun setupFavoritesList(catalogItems: List<ItemModel>) {
        val taxLabels = TaxesManager.getAllTaxes().map { it.code }
        favoritesAdapter = FavoriteItemsAdapter(taxLabels) {
            invoiceAdapter?.notifyDataSetChanged()
            updateUI()
        }

        favoritesAdapter?.setData(catalogItems.reversed().toMutableList())

        binding.invoiceFavoritesRecycler.adapter = favoritesAdapter
    }

    private fun setupSelectableItemsList(catalogItems: MutableList<ItemModel>) {
        val taxLabels = TaxesManager.getAllTaxes().map { it.code }
        selectableItemsAdapter = SelectableItemsAdapter(taxLabels) {
            invoiceAdapter?.notifyDataSetChanged()
            favoritesAdapter?.notifyDataSetChanged()
            updateUI()
        }

        selectableItemsAdapter?.setData(catalogItems)
    }

    private fun startScanActivity() {
        Dexter.withContext(activity)
            .withPermission(Manifest.permission.CAMERA)
            .withListener(object : PermissionListener {
                override fun onPermissionGranted(response: PermissionGrantedResponse) {
                    baseActivity()?.let {
                        val intent = Intent(context, BarcodeScannerActivity::class.java)
                        @Suppress("DEPRECATION")
                        startActivityForResult(intent, SCAN_BARCODE_REQUEST)
                    }
                }

                override fun onPermissionDenied(response: PermissionDeniedResponse) {
                    toast(getString(R.string.denied_permission))
                }

                override fun onPermissionRationaleShouldBeShown(
                    permission: PermissionRequest,
                    token: PermissionToken
                ) {/* ... */
                    token.continuePermissionRequest()
                }
            }).check()
    }

    private fun signInvoiceListener() {
        if (isSignInProgress) return

        findV4TaxError()?.let { errorMessage ->
            AlertDialogHelper.showSimpleAlertDialog(activity, errorMessage)
            return
        }

        // VSDC Server selected
        val isVSDCSelected = prefService.useVSDCServer()

        val useCachedCredentials = !isCacheStale(prefService.getCredentialsTime())

        // Get PAC from session
        if (isVSDCSelected) {
            val invoicePac = AppSession.pacCode.uppercase(Locale.getDefault())
            when {
                invoicePac.isNotEmpty() and useCachedCredentials -> signVsdcInvoiceReceipt(
                    invoicePac
                )

                invoicePac.isEmpty() -> showPacInputDialog()
                else -> showPacInputDialog()
            }
            return
        }

        // ESDC selected
        val invoicePin = AppSession.pinCode
        when {
            invoicePin.isNotEmpty() and useCachedCredentials -> verifyEsdcPin(invoicePin)
            invoicePin.isEmpty() -> showPinInputDialog()
            else -> showPinInputDialog()
        }
    }

    /**
     * Under v4 every tax label on the invoice must be in the current tax rates with a
     * known category type, otherwise the tax-excluded amounts would be wrong.
     */
    private fun findV4TaxError(): String? {
        if (protocolVersion != ProtocolVersion.V4) return null

        val currentTaxes = TaxesManager.getAllTaxes().associateBy { it.code }
        val invoiceLabels = InvoiceManager.selectedItems
            .flatMap { item -> item.tax.map { it.code } }
            .distinct()

        invoiceLabels.firstOrNull { it !in currentTaxes }?.let {
            return getString(R.string.error_v4_unknown_tax_label, it)
        }

        invoiceLabels.firstOrNull { currentTaxes.getValue(it).categoryType !in knownCategoryTypes }
            ?.let { return getString(R.string.error_v4_unknown_tax_category, it) }

        return null
    }

    private fun createVsdcService(): ApiService? {
        return try {
            val activeCertName = prefService.loadActiveCertName()
            val pfxPass = prefService.loadPfxPass(activeCertName)
            val cert = CertManager.loadCert(activeCertName)

            val ca = CertAuthority.certificateParams(cert!!.pfxData, pfxPass)

            APIClient.vsdc(ca)
        } catch (ex: Exception) {
            // KeyStore load, missing certificate, invalid V-SDC address or TLS setup
            null
        }
    }

    private fun createESDCService(): ApiServiceESDC? {
        val esdcEndpoint = prefService.loadEsdcEndpoint()
        return APIClient.esdc(esdcEndpoint)
    }

    private fun verifyEsdcPin(pinCode: String) {
        setSignInProgress(true)
        val loadingDialog = createLoadingDialog(R.string.loading_please_wait)

        val esdcService = createESDCService()
        val verifyRequest = esdcService?.verifyPin(protocolVersion.value, pinCode)

        if (esdcService == null || verifyRequest == null) {
            finishSigning(loadingDialog)
            showLongToast(R.string.toast_esdc_address_invalid)
            return
        }

        verifyRequest.enqueue(object : Callback<String> {
            override fun onFailure(call: Call<String>, t: Throwable) {
                // Do not resend the same PIN silently on the next Finish
                AppSession.pinCode = ""
                finishSigning(loadingDialog)
                showLongToast(R.string.error_sdc_network)
            }

            override fun onResponse(call: Call<String>, response: Response<String>) {
                if (response.isSuccessful.not()) {
                    AppSession.pinCode = ""
                    finishSigning(loadingDialog)
                    showSdcErrorResponse(response.code(), readErrorBody(response))
                    return
                }

                val cardStatus = response.body().orEmpty()
                if (cardStatus == "0100") {
                    //PIN is valid save it to session
                    AppSession.pinCode = pinCode
                    prefService.saveCredentialsTime()
                    showToast(SdcErrorHelper.messageForStatus(cardStatus))
                    signEsdcInvoice(esdcService, loadingDialog)
                    return
                }

                AppSession.pinCode = ""
                // Status codes only, never the PIN or the raw body
                val statusCode = cardStatus.takeIf { it.matches(statusCodeRegex) } ?: "unexpected"
                recordNonFatal("PIN verification failed: $statusCode")

                finishSigning(loadingDialog)
                showLongToast(SdcErrorHelper.messageForStatus(cardStatus))
            }
        })
    }

    private fun showPinInputDialog() {
        val PIN_INPUT_LENGTH = 4

        MaterialDialog(requireContext()).show {
            title(R.string.title_enter_pin)
            customView(R.layout.dialog_pin_layout)

            // Add input listener
            val pinBinding = DialogPinLayoutBinding.bind(getCustomView())
            pinBinding.pinInputView.onTextChanged { inputText ->
                setActionButtonEnabled(WhichButton.NEUTRAL, inputText.length == PIN_INPUT_LENGTH)
                if (inputText.length == PIN_INPUT_LENGTH) {
                    signInvoiceWithPin(this)
                    dismiss()
                }
            }

            setActionButtonEnabled(WhichButton.NEUTRAL, getClipboardText().isNotEmpty())
            @Suppress("DEPRECATION")
            neutralButton(R.string.paste_and_sign) {
                val clipboardText = getClipboardText()
                val pinBinding = DialogPinLayoutBinding.bind(getCustomView())
                pinBinding.pinInputView.setText(clipboardText)
                dismiss()
            }

            negativeButton(R.string.cancel) {
                dismiss()
            }

        }
    }

    private fun signInvoiceWithPin(it: MaterialDialog) {
        val pinBinding = DialogPinLayoutBinding.bind(it.getCustomView())
        val inputPin = pinBinding.pinInputView.text.toString()
        verifyEsdcPin(inputPin)
    }

    private fun getClipboardText(): CharSequence {
        val clipboard = activity?.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val item = clipboard.primaryClip?.getItemAt(0)

        return item?.text?.trim() ?: ""
    }

    private fun showPacInputDialog() {
        val PAC_INPUT_LENGTH = 6

        MaterialDialog(requireContext()).show {
            title(R.string.title_enter_pac)
            customView(R.layout.dialog_pac_layout)

            val pacBinding = DialogPacLayoutBinding.bind(getCustomView())
            pacBinding.pacInputView.onTextChanged { inputText ->
                if (inputText.length == PAC_INPUT_LENGTH) {
                    val inputPac = pacBinding.pacInputView.text.toString()
                        .uppercase(Locale.getDefault())
                    signVsdcInvoiceReceipt(inputPac)
                    dismiss()
                }
            }

            setActionButtonEnabled(WhichButton.NEUTRAL, getClipboardText().isNotEmpty())
            @Suppress("DEPRECATION")
            neutralButton(R.string.paste_and_sign) {
                val clipboardText = getClipboardText()
                val pacBinding = DialogPacLayoutBinding.bind(getCustomView())
                pacBinding.pacInputView.setText(clipboardText)
            }

            negativeButton(R.string.cancel) {
                dismiss()
            }
        }
    }

    private fun showConfirmResetDialog() {
        MaterialDialog(requireContext()).show {
            title(text = getString(R.string.title_caution))
            message(text = getString(R.string.invoice_reset_message))

            negativeButton(R.string.btn_close)
            positiveButton(R.string.btn_reset_invoice) {
                resetInvoice()
            }
        }
    }

    private fun showDateTimePicker() {
        MaterialDialog(requireContext()).show {

            val refTimeBtn = binding.invoiceRefTimeButton
            val refTimeLabel = binding.invoiceRefDTLabel

            dateTimePicker(show24HoursView = true) { _, dateTime ->
                val simpleDateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZZ")
                val timeString = simpleDateFormat.format(dateTime.time)

                refTimeLabel?.visibility = View.VISIBLE
                refTimeLabel?.text = getString(R.string.ref_dt)

                refTimeBtn?.text = formatDate(timeString)

                validateInvoice()
            }

            @Suppress("DEPRECATION")
            neutralButton(R.string.reset) {
                refTimeLabel?.visibility = View.INVISIBLE
                refTimeLabel?.text = ""

                refTimeBtn?.text = ""
                refTimeBtn?.hint = getString(R.string.ref_dt)
            }
        }
    }

    private fun showDatePicker(onDateSelected: (date: String?) -> Unit) {
        MaterialDialog(requireContext()).show {
            datePicker { _, date ->
                val simpleDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                onDateSelected(simpleDateFormat.format(date.time))
            }

            @Suppress("DEPRECATION")
            neutralButton(R.string.reset) {
                onDateSelected(null)
            }
        }
    }

    @SuppressLint("CheckResult")
    private fun showDocumentFunctionDialog() {
        val options = listOf(getString(R.string.document_function_none)) +
                DocumentFunction.entries.map { it.value }
        val selectedIndex = documentFunction?.let { it.ordinal + 1 } ?: 0

        MaterialDialog(requireContext()).show {
            title(R.string.document_function)

            listItemsSingleChoice(
                items = options,
                initialSelection = selectedIndex
            ) { _, index, _ ->
                setDocumentFunction(DocumentFunction.entries.getOrNull(index - 1))
            }
        }
    }

    private fun createLoadingDialog(@StringRes stringId: Int = R.string.loading_please_wait): MaterialDialog =
        MaterialDialog(requireContext()).show {
            customView(R.layout.dialog_loading)
            val loadingBinding = DialogLoadingBinding.bind(getCustomView())
            loadingBinding.loadingDialogText.text = getString(stringId)

            cancelable(false)  // calls setCancelable on the underlying dialog
            cancelOnTouchOutside(false)  // calls setCanceledOnTouchOutside on the underlying dialog
        }

    private fun buildInvoiceRequest(): InvoiceRequest {
        val invoiceRequest = InvoiceRequest()

        val selectedCashier = Cashier().queryFirst { equalTo("isChecked", true) }
        val cashierId =
            if (selectedCashier?.id.isNullOrBlank()) null else selectedCashier?.id.orEmpty()

        val referentDocNo = binding.invoiceRefNumberInput.stringOrNull()

        val refDTText = binding.invoiceRefTimeButton.text.toString()
        val refDT = refDTText.ifBlank { null }

        with(invoiceRequest) {
            invoiceNumber = BuildConfig.VERSION_NAME
            paymentType = binding.invoicePaymentSelect.tag as String
            transactionType = binding.invoiceTransactionTypeSelect.tag as String?
            invoiceType = binding.invoiceTypeSelect.tag as String
            cashier = cashierId
            buyerId = binding.invoiceBuyerTinInput.stringOrNull()
            buyerCostCenterId = binding.invoiceBuyerCostCenterInput.stringOrNull()
            referentDocumentNumber = referentDocNo
            referentDocumentDT = refDT
            payment = listOf(PaymentItem(invoiceSumAmount, paymentType))
            items = collectSelectedItems()
        }

        return invoiceRequest
    }

    private fun prepareInvoiceRequestBody(): InvoiceRequest {
        val invoiceRequest = buildInvoiceRequest()

        val gsonBuilder = GsonBuilder().serializeNulls().create()
        val jsonRequest = gsonBuilder.toJson(invoiceRequest)

        invoiceRequest.hash = jsonRequest.md5

        return invoiceRequest
    }

    private fun prepareInvoiceRequestBodyV4(): InvoiceRequestV4 {
        val invoiceRequest = buildInvoiceRequest()
        val invoiceRequestV4 = InvoiceRequestV4()

        with(invoiceRequestV4) {
            dateOfSupply = this@InvoiceFragment.dateOfSupply
            documentFunction = this@InvoiceFragment.documentFunction?.value
            invoiceNumber = invoiceRequest.invoiceNumber
            paymentType = invoiceRequest.paymentType
            transactionType = invoiceRequest.transactionType
            invoiceType = invoiceRequest.invoiceType
            invoiceCategory = binding.invoiceCategorySelect.tag as String
            cashier = invoiceRequest.cashier
            buyerId = invoiceRequest.buyerId
            buyerCostCenterId = invoiceRequest.buyerCostCenterId
            referentDocumentNumber = invoiceRequest.referentDocumentNumber
            referentDocumentDT = invoiceRequest.referentDocumentDT
            payment = invoiceRequest.payment.map { PaymentItemV4(it.amount, it.paymentType) }
            items = mapItemsToV4(invoiceRequest.items)
            invoiceAdditionalFields = collectInvoiceAdditionalFields()
        }

        val gsonBuilder = GsonBuilder().serializeNulls().create()
        val jsonRequest = gsonBuilder.toJson(invoiceRequestV4)

        invoiceRequestV4.hash = jsonRequest.md5

        return invoiceRequestV4
    }

    private fun mapItemsToV4(items: List<Item>): List<ItemV4> {
        val currentTaxes = TaxesManager.getAllTaxes().associateBy { it.code }

        return items.zip(InvoiceManager.selectedItems) { item, selectedItem ->
            val rates = item.labels.mapNotNull { currentTaxes[it] }.map {
                TaxExcludedCalculator.LabelRate(it.rate, it.categoryType)
            }
            val taxExcluded =
                TaxExcludedCalculator.calculate(item.totalAmount, item.quantity, rates)

            ItemV4().apply {
                name = item.name
                gtin = item.gtin
                quantity = item.quantity
                labels = item.labels
                unitPrice = item.unitPrice
                totalAmount = item.totalAmount
                unitPriceTaxExcluded = taxExcluded.unitPriceTaxExcluded
                taxableAmount = taxExcluded.taxableAmount
                itemAdditionalFields = additionalFieldsOf(
                    "unit" to selectedItem.unit?.stringOrNull(),
                    "itemCode" to selectedItem.itemCode?.stringOrNull()
                )
            }
        }
    }

    private fun collectInvoiceAdditionalFields(): Map<String, String>? {
        val creditNoteExplanation = binding.invoiceCreditNoteExplanationInput.stringOrNull()
            .takeIf { documentFunction == DocumentFunction.CREDIT_NOTE }
        val debitNoteExplanation = binding.invoiceDebitNoteExplanationInput.stringOrNull()
            .takeIf { documentFunction == DocumentFunction.DEBIT_NOTE }

        return additionalFieldsOf(
            "buyerName" to binding.invoiceBuyerNameInput.stringOrNull(),
            "buyerAddress" to binding.invoiceBuyerAddressInput.stringOrNull(),
            "sellerBankAccount" to binding.invoiceSellerBankAccountInput.stringOrNull(),
            "invoiceNote" to binding.invoiceNoteInput.stringOrNull(),
            "paymentDueDate" to paymentDueDate,
            "projectName" to binding.invoiceProjectNameInput.stringOrNull(),
            "creditNoteExplanation" to creditNoteExplanation,
            "debitNoteExplanation" to debitNoteExplanation
        )
    }

    private fun additionalFieldsOf(vararg fields: Pair<String, String?>): Map<String, String>? =
        fields.mapNotNull { (key, value) -> value?.let { key to it } }.toMap().ifEmpty { null }

    private fun collectSelectedItems(): ArrayList<Item> {
        val items: ArrayList<Item> = arrayListOf()

        InvoiceManager.selectedItems.forEach {
            val item = Item()

            val gtin = it.barcode.ifEmpty { null }

            val taxLabels = arrayListOf<String>()
            it.tax.mapTo(taxLabels) { label -> label.code }

            with(item) {
                name = it.name
                quantity = it.quantity.roundingToDecimal(3)
                labels = taxLabels
                totalAmount = (it.price * it.quantity).roundingToDecimal(2)
                unitPrice = it.price.roundingToDecimal(2)
                this.gtin = gtin
            }
            items.add(item)
        }

        return items
    }

    private fun showSearchableItemsBottomSheet() {
        MaterialDialog(requireContext(), BottomSheet(LayoutMode.MATCH_PARENT)).show {
            customView(R.layout.dialog_searchable_items)

            val searchBinding = DialogSearchableItemsBinding.bind(getCustomView())
            searchBinding.searchableItemsRecycler.adapter = selectableItemsAdapter

            searchBinding.searchInput.onTextChanged { query ->
                selectableItemsAdapter?.filter(query)
            }
        }
    }

    private fun showBottomDialog(invoiceOption: InvoiceOption) =
        InvoiceBottomDialog.showBottomDialog(
            activity?.supportFragmentManager,
            invoiceOption.value,
            this
        )

    private fun signVsdcInvoiceReceipt(inputPac: String) {
        setSignInProgress(true)
        val loadingDialog = createLoadingDialog(R.string.loading_please_wait)

        AppSession.pacCode = inputPac
        prefService.saveCredentialsTime()

        runAsync {
            // Loading the certificate and building the TLS client is slow
            val vsdcService = createVsdcService()

            runOnUiThread {
                if (vsdcService == null) {
                    AppSession.resetSessionCredentials()
                    finishSigning(loadingDialog)
                    showLongToast(R.string.error_invalid_vsdc)
                    return@runOnUiThread
                }

                signWithPendingCheck(
                    loadingDialog,
                    createInvoice = { requestId ->
                        when (protocolVersion) {
                            ProtocolVersion.V3 -> vsdcService.createInvoice(
                                protocolVersion.value,
                                inputPac,
                                requestId,
                                prepareInvoiceRequestBody()
                            )

                            ProtocolVersion.V4 -> vsdcService.createInvoiceV4(
                                protocolVersion.value,
                                inputPac,
                                requestId,
                                prepareInvoiceRequestBodyV4()
                            )
                        }
                    },
                    getInvoice = { version, requestId ->
                        vsdcService.getInvoice(version, inputPac, requestId)
                    }
                )
            }
        }
    }

    private fun signEsdcInvoice(esdcService: ApiServiceESDC, loadingDialog: MaterialDialog) {
        signWithPendingCheck(
            loadingDialog,
            createInvoice = { requestId ->
                when (protocolVersion) {
                    ProtocolVersion.V3 -> esdcService.createInvoice(
                        protocolVersion.value,
                        requestId,
                        prepareInvoiceRequestBody()
                    )

                    ProtocolVersion.V4 -> esdcService.createInvoiceV4(
                        protocolVersion.value,
                        requestId,
                        prepareInvoiceRequestBodyV4()
                    )
                }
            },
            getInvoice = { version, requestId ->
                esdcService.getInvoice(version, requestId)
            }
        )
    }

    /**
     * A request id is pending when an earlier sign request ended without a known outcome.
     * That invoice may be signed already, so ask the SDC first and send a new request
     * only when it was not signed.
     */
    private fun signWithPendingCheck(
        loadingDialog: MaterialDialog,
        createInvoice: (requestId: String) -> Call<InvoiceResponse>,
        getInvoice: (version: String, requestId: String) -> Call<InvoiceResponse>
    ) {
        if (_binding == null) {
            finishSigning(loadingDialog)
            return
        }

        val journalData = collectJournalData()
        val pendingRequestId = prefService.loadPendingSignRequestId()

        if (pendingRequestId.isEmpty()) {
            sendSignRequest(loadingDialog, journalData, createInvoice, getInvoice)
            return
        }

        // The pending request was sent to another SDC, which can not be asked from here.
        // A request saved by an older build has no stored target and is looked up as before.
        val pendingTarget = prefService.loadPendingSignTarget()
        if (pendingTarget.isNotEmpty() && pendingTarget != currentSignTarget()) {
            finishSigning(loadingDialog)
            showSignOutcomeUnknownDialog()
            return
        }

        // The SDC finds an invoice only through the protocol version it was signed with.
        // A request saved by an older build has no stored version, so use the current one.
        val pendingVersion =
            prefService.loadPendingSignProtocolVersion().ifEmpty { protocolVersion.value }

        lookupSignedInvoice(
            loadingDialog,
            pendingVersion,
            pendingRequestId,
            getInvoice,
            onFound = { signedInvoice ->
                handleRecoveredInvoice(loadingDialog, signedInvoice, journalData)
            },
            onNotFound = {
                prefService.clearPendingSignRequest()
                sendSignRequest(loadingDialog, journalData, createInvoice, getInvoice)
            }
        )
    }

    /** Identifies the SDC a sign request goes to: the E-SDC endpoint or the active V-SDC certificate */
    private fun currentSignTarget(): String =
        if (prefService.useVSDCServer()) {
            "vsdc:${prefService.loadActiveCertName()}"
        } else {
            "esdc:${prefService.loadEsdcEndpoint()}"
        }

    private fun sendSignRequest(
        loadingDialog: MaterialDialog,
        journalData: SignJournalData,
        createInvoice: (requestId: String) -> Call<InvoiceResponse>,
        getInvoice: (version: String, requestId: String) -> Call<InvoiceResponse>
    ) {
        // The request body is built from the form
        if (_binding == null) {
            finishSigning(loadingDialog)
            return
        }

        // RequestId (max 32 chars) lets the SDC find this invoice if the response is lost
        val requestId = UUID.randomUUID().toString().replace("-", "")
        val call = createInvoice(requestId)

        prefService.savePendingSignRequest(
            requestId,
            journalData.toJson(),
            protocolVersion.value,
            currentSignTarget()
        )
        call.enqueue(onSignInvoiceCallback(loadingDialog, requestId, journalData, getInvoice))
    }

    private fun onSignInvoiceCallback(
        dialog: MaterialDialog,
        requestId: String,
        journalData: SignJournalData,
        getInvoice: (version: String, requestId: String) -> Call<InvoiceResponse>
    ): Callback<InvoiceResponse> {
        return object : Callback<InvoiceResponse> {
            override fun onFailure(call: Call<InvoiceResponse>, t: Throwable) {
                when (SdcErrorHelper.classifySignFailure(t)) {
                    SdcErrorHelper.SignFailure.NOT_SENT -> {
                        // The SDC was never reached: keep the form and the credentials
                        prefService.clearPendingSignRequest()
                        finishSigning(dialog)
                        showLongToast(R.string.error_sdc_network)
                    }

                    SdcErrorHelper.SignFailure.OUTCOME_UNKNOWN -> {
                        recordNonFatal("Sign outcome unknown: ${t.javaClass.simpleName}")
                        lookupSignedInvoice(
                            dialog,
                            protocolVersion.value,
                            requestId,
                            getInvoice,
                            onFound = { onSentInvoiceFound(dialog, it, journalData) },
                            onNotFound = { onSignNotFoundAfterUnknownOutcome(dialog) }
                        )
                    }
                }
            }

            override fun onResponse(call: Call<InvoiceResponse>, res: Response<InvoiceResponse>) {
                if (res.isSuccessful) {
                    val invoiceResponse = res.body()
                    if (invoiceResponse == null) {
                        recordNonFatal("Sign outcome unknown: HTTP ${res.code()} without body")
                        lookupSignedInvoice(
                            dialog,
                            protocolVersion.value,
                            requestId,
                            getInvoice,
                            onFound = { onSentInvoiceFound(dialog, it, journalData) },
                            onNotFound = { onSignNotFoundAfterUnknownOutcome(dialog) }
                        )
                        return
                    }

                    handleSuccessfulInvoiceSign(dialog, invoiceResponse, journalData)
                    return
                }

                // A gateway error: the SDC behind the gateway may have signed the invoice
                if (res.code() == 502 || res.code() == 504) {
                    recordNonFatal("Sign outcome unknown: HTTP ${res.code()}")
                    lookupSignedInvoice(
                        dialog,
                        protocolVersion.value,
                        requestId,
                        getInvoice,
                        onFound = { onSentInvoiceFound(dialog, it, journalData) },
                        onNotFound = { onSignNotFoundAfterUnknownOutcome(dialog) }
                    )
                    return
                }

                // The SDC rejected the request, the invoice is not signed
                prefService.clearPendingSignRequest()
                finishSigning(dialog)
                handleSignErrorResponse(res.code(), readErrorBody(res))
            }
        }
    }

    /**
     * Get Last Signed Invoice for [requestId] through protocol [version]: calls [onFound] or [onNotFound];
     * when the lookup itself fails the request id stays pending and nothing new is sent.
     */
    private fun lookupSignedInvoice(
        dialog: MaterialDialog,
        version: String,
        requestId: String,
        getInvoice: (version: String, requestId: String) -> Call<InvoiceResponse>,
        onFound: (signedInvoice: InvoiceResponse) -> Unit,
        onNotFound: () -> Unit
    ) {
        getInvoice(version, requestId).enqueue(object : Callback<InvoiceResponse> {
            override fun onFailure(call: Call<InvoiceResponse>, t: Throwable) {
                onSignLookupFailed(dialog, "Sign lookup failed: ${t.javaClass.simpleName}")
            }

            override fun onResponse(call: Call<InvoiceResponse>, res: Response<InvoiceResponse>) {
                if (res.isSuccessful.not()) {
                    onSignLookupFailed(dialog, "Sign lookup failed: HTTP ${res.code()}")
                    return
                }

                val signedInvoice = res.body()
                if (signedInvoice == null || signedInvoice.invoiceNumber.isNullOrEmpty()) {
                    onNotFound()
                    return
                }

                // The lookup returns sdcDateTime in UTC without an offset
                signedInvoice.sdcDateTime = signedInvoice.sdcDateTime?.let { SdcDateTime.withLocalOffset(it) }
                onFound(signedInvoice)
            }
        })
    }

    /** The request sent in this attempt was signed: same sale as the form */
    private fun onSentInvoiceFound(
        dialog: MaterialDialog,
        signedInvoice: InvoiceResponse,
        journalData: SignJournalData
    ) {
        handleSuccessfulInvoiceSign(dialog, signedInvoice, journalData)
    }

    /**
     * An older pending request was signed. It belongs to the sale persisted with its
     * request id, which may not be the sale on the form now: the form is reset only
     * when it is the same sale, otherwise it stays unsigned for the cashier to review.
     */
    private fun handleRecoveredInvoice(
        dialog: MaterialDialog,
        signedInvoice: InvoiceResponse,
        currentData: SignJournalData
    ) {
        val pendingData = SignJournalData.fromJson(prefService.loadPendingSignJournalData())

        if (pendingData != null && pendingData.isSameSale(currentData)) {
            handleSuccessfulInvoiceSign(dialog, signedInvoice, pendingData)
            return
        }

        if (pendingData == null) {
            recordNonFatal("Recovered invoice without journal data")
        }

        // Never the current form: it is a different, unsigned sale
        val isJournalSaved = saveSignedInvoice(signedInvoice, pendingData ?: SignJournalData.EMPTY)
        finishSigning(dialog)

        if (isAdded.not() || _binding == null) return

        if (isJournalSaved.not()) {
            longToast(getString(R.string.error_journal_save_failed))
        }

        MaterialDialog(requireContext()).show {
            title(R.string.title_recovered_invoice)
            message(R.string.msg_recovered_invoice)
            cancelable(false)
            cancelOnTouchOutside(false)

            // "normal": closing this receipt must not close a copy/refund screen
            positiveButton(R.string.ok) {
                showReceipt(signedInvoice, "normal")
            }
        }
    }

    /**
     * The SDC may still be processing the request, and some SDCs never find an invoice
     * through the lookup. Keep the request id pending, the next Finish checks it again.
     */
    private fun onSignNotFoundAfterUnknownOutcome(dialog: MaterialDialog) {
        onSignLookupFailed(dialog, "Sign lookup found no invoice right after an unknown outcome")
    }

    private fun onSignLookupFailed(dialog: MaterialDialog, reason: String) {
        recordNonFatal(reason)
        finishSigning(dialog)
        showSignOutcomeUnknownDialog()
    }

    private fun showSignOutcomeUnknownDialog() {
        if (isAdded.not()) return

        MaterialDialog(requireContext()).show {
            title(R.string.title_sign_outcome_unknown)
            message(R.string.msg_sign_outcome_unknown)
            cancelable(false)
            cancelOnTouchOutside(false)

            positiveButton(R.string.ok)

            // Escape hatch for an SDC that never answers the lookup
            @Suppress("DEPRECATION")
            neutralButton(R.string.btn_discard_sign_check) {
                prefService.clearPendingSignRequest()
            }
        }
    }

    private fun handleSignErrorResponse(httpCode: Int, errorBody: String?) {
        val error = ErrorResponse.parse(errorBody)

        // Status and TaxCore error codes only, never the body
        val errorCodes = error?.errorCodes.orEmpty().filter { code -> code.all { it.isDigit() } }
        recordNonFatal("Sign request failed: HTTP $httpCode codes=$errorCodes")

        // Validation errors keep the PAC/PIN, only rejected credentials are reset
        if (SdcErrorHelper.isCredentialError(httpCode, errorBody, error)) {
            AppSession.resetSessionCredentials()
        }

        showSdcErrorResponse(httpCode, errorBody, error)
    }

    private fun showSdcErrorResponse(
        httpCode: Int,
        errorBody: String?,
        error: ErrorResponse? = ErrorResponse.parse(errorBody)
    ) {
        if (isAdded.not()) return

        val message = when {
            SdcErrorHelper.isPacError(errorBody) -> getString(R.string.error_provide_valid_pac)
            error == null -> getString(R.string.error_general_with_code, httpCode)
            else -> SdcErrorHelper.describe(error) { code ->
                SdcErrorHelper.messageFor(code)?.let { getString(it) } ?: code
            } ?: getString(R.string.error_general)
        }

        AlertDialogHelper.showSimpleAlertDialog(activity, message)
    }

    private fun readErrorBody(response: Response<*>): String? = try {
        response.errorBody()?.string()
    } catch (e: IOException) {
        null
    }

    private fun handleSuccessfulInvoiceSign(
        dialog: MaterialDialog,
        signedInvoice: InvoiceResponse,
        journalData: SignJournalData
    ) {
        // The invoice is signed: store it first and without the view,
        // the screen may be gone by the time the response arrives
        val isJournalSaved = saveSignedInvoice(signedInvoice, journalData)
        finishSigning(dialog)

        if (isAdded.not() || _binding == null) {
            // The screen is gone; drop the signed items so the sale is not offered again
            InvoiceManager.selectedItems.clear()
            return
        }

        if (isJournalSaved.not()) {
            longToast(getString(R.string.error_journal_save_failed))
        }

        resetInvoice()
        showReceipt(signedInvoice)
    }

    /** Saves a signed invoice to the journal; returns false when that failed */
    private fun saveSignedInvoice(signedInvoice: InvoiceResponse, journalData: SignJournalData): Boolean {
        prefService.saveEsdcLocation(signedInvoice.locationName)

        val isJournalSaved = try {
            saveJournalItem(signedInvoice, journalData)
            true
        } catch (e: Exception) {
            // Exception type only, Realm messages can contain the journal
            recordNonFatal("Journal save failed after sign: ${e.javaClass.simpleName}")
            false
        }

        // Keep the request id pending when the journal entry is missing,
        // the next sign attempt finds the invoice again and stores it
        if (isJournalSaved) {
            prefService.clearPendingSignRequest()
        }

        return isJournalSaved
    }

    private fun showReceipt(signedInvoice: InvoiceResponse, fragmentType: String = invoiceActionType) {
        val fragmentManager = activity?.supportFragmentManager ?: return

        // Showing a dialog after onSaveInstanceState throws; show it on resume instead
        if (fragmentManager.isStateSaved) {
            unshownReceipt = signedInvoice to fragmentType
            return
        }

        FiscalInvoiceFragment.showFiscalDialog(
            fragmentManager,
            signedInvoice.journal.toString(),
            signedInvoice.verificationQRCode.orEmpty(),
            signedInvoice.invoiceNumber.toString(),
            signedInvoice.verificationUrl,
            fragmentType
        )
    }

    /** Journal fields of the form; items serialized now, as the journal stores them */
    private fun collectJournalData() = SignJournalData(
        buyerId = binding.invoiceBuyerTinInput.text.toString(),
        paymentType = binding.invoicePaymentSelect.tag as String,
        transactionType = binding.invoiceTransactionTypeSelect.tag as String,
        invoiceType = binding.invoiceTypeSelect.tag as String,
        buyerCostCenter = binding.invoiceBuyerCostCenterInput.text.toString(),
        itemsJson = JournalManager.itemsToJson(InvoiceManager.selectedItems)
    )

    private fun saveJournalItem(signedInvoice: InvoiceResponse, journalData: SignJournalData) {
        JournalManager.saveItem(
            body = signedInvoice,
            buyerId = journalData.buyerId,
            paymentType = journalData.paymentType,
            transactionType = journalData.transactionType,
            invoiceType = journalData.invoiceType,
            buyerCostCenter = journalData.buyerCostCenter,
            invoiceItemsJson = journalData.itemsJson
        )
    }

    private fun setSignInProgress(inProgress: Boolean) {
        isSignInProgress = inProgress
        if (_binding != null) {
            validateInvoice()
        }
    }

    private fun finishSigning(dialog: MaterialDialog) {
        // The activity may have been recreated while the request was in flight,
        // dismissing a dialog whose window is gone throws
        if (dialog.isShowing && dialog.window?.decorView?.isAttachedToWindow == true) {
            dialog.dismiss()
        }
        setSignInProgress(false)
    }

    private fun showToast(@StringRes messageId: Int) {
        if (isAdded) toast(getString(messageId))
    }

    private fun showLongToast(@StringRes messageId: Int) {
        if (isAdded) longToast(getString(messageId))
    }

    private fun recordNonFatal(message: String) {
        FirebaseCrashlytics.getInstance().recordException(IllegalStateException(message))
    }

    private fun resetInvoice() {
        isNewInvoiceTypeCopy = false
        isNewTransactionTypeRefund = false

        binding.invoiceRefNumberInput.setText("")
        binding.invoiceRefTimeButton.text = ""
        binding.invoiceBuyerTinInput.setText("")
        binding.invoiceBuyerCostCenterInput.setText("")

        binding.invoiceTypeSelect.tag = NORMAL.value
        binding.invoiceTypeSelect.text = getString(R.string.normal)

        binding.invoiceTransactionTypeSelect.tag = SALE.value
        binding.invoiceTransactionTypeSelect.text = getString(R.string.sale)

        binding.invoicePaymentSelect.tag = CASH.value
        binding.invoicePaymentSelect.text = getString(R.string.cash)

        binding.invoiceCategorySelect.tag = InvoiceCategory.B2C.value
        binding.invoiceCategorySelect.text = getString(R.string.invoice_category_b2c)

        resetV4Fields()

        InvoiceManager.selectedItems.clear()

        initInvoiceItems()

        updateUI()
    }

    private fun updateSum() {
        invoiceAdapter?.let { adapter ->
            invoiceSumAmount = adapter.getInvoiceItems().sumOf { it.price * it.quantity }

            binding.invoiceSumLabel.text = "$currency ${invoiceSumAmount.roundLocalized(2)}"
        }

        validateInvoice()
    }

    private fun validateInvoice() {
        val invoiceType = binding.invoiceTypeSelect.text as String
        val invoiceTypeTag = binding.invoiceTypeSelect.tag as String?

        val transactionType = binding.invoiceTransactionTypeSelect.text as String
        val transactionTypeTag = binding.invoiceTransactionTypeSelect.tag as String?

        val paymentType = binding.invoicePaymentSelect.text as String
        val paymentTypeTag = binding.invoicePaymentSelect.tag as String?

        val refValid = isRefInputValid()
        val buyerIdError = findBuyerIdError()

        val isSubmitEnabled = hasInvoiceItems() and
                invoiceType.isNotBlank() and
                invoiceTypeTag.orEmpty().isNotBlank() and
                transactionType.isNotBlank() and
                transactionTypeTag.orEmpty().isNotBlank() and
                paymentType.isNotBlank() and
                paymentTypeTag.orEmpty().isNotBlank() and
                refValid and
                (buyerIdError == null)

        if (isRefInputRequired()) {
            binding.invoiceRefNumberLayout.error = getString(R.string.error_ref_doc_required)
        }

        binding.invoiceRefNumberLayout.isErrorEnabled = refValid.not()

        buyerIdError?.let {
            binding.invoiceBuyerTinLayout.error = getString(it)
        }
        binding.invoiceBuyerTinLayout.isErrorEnabled = buyerIdError != null

        binding.invoiceFinishButton.isEnabled = isSubmitEnabled and isSignInProgress.not()
    }

    @StringRes
    private fun findBuyerIdError(): Int? {
        if (protocolVersion != ProtocolVersion.V4) return null
        if (binding.invoiceBuyerTinInput.stringOrNull() != null) return null

        val invoiceCategory = InvoiceCategory.valueOf(binding.invoiceCategorySelect.tag as String)
        return when {
            invoiceCategory.requiresBuyerId -> R.string.error_buyer_id_required
            dateOfSupply != null -> R.string.error_buyer_id_required_date_of_supply
            else -> null
        }
    }

    private fun isRefInputValid(): Boolean {
        val invoiceRef = binding.invoiceRefNumberInput.text.toString()

        return if (isRefInputRequired()) {
            invoiceRef.isNotEmpty() and invoiceRef.matches(invoiceRefRegex)
        } else {
            invoiceRef.isEmpty() or invoiceRef.matches(invoiceRefRegex)
        }
    }

    private fun isRefInputRequired(): Boolean =
        isNewInvoiceTypeCopy or isNewTransactionTypeRefund or (documentFunction != null)

    private fun hasInvoiceItems(): Boolean = invoiceAdapter?.getInvoiceItems()?.isNotEmpty()
        ?: false

    // INVOICE TYPE

    private fun findInvoiceTypeName(invoiceType: String): String {
        return when (invoiceType.lowercase()) {
            NORMAL.value -> getString(R.string.normal)
            PROFORMA.value -> getString(R.string.proforma)
            COPY.value -> getString(R.string.copy)
            TRAINING.value -> getString(R.string.training)
            // Unknown or empty (journal entry recovered without data): no crash
            else -> ""
        }
    }

    // PAYMENT TYPE

    private fun findPaymentTypeName(paymentType: String): String {
        return when (paymentType.lowercase()) {
            CASH.value -> getString(R.string.cash)
            CARD.value -> getString(R.string.card)
            OTHER.value -> getString(R.string.other)
            CHECK.value -> getString(R.string.check)
            WIRE_TRANSFER.value -> getString(R.string.wiretransfer)
            VOUCHER.value -> getString(R.string.voucher)
            MOBILE_MONEY.value -> getString(R.string.mobile_money)
            // Unknown or empty (journal entry recovered without data): no crash
            else -> ""
        }
    }

    // TRANSACTION TYPE

    private fun findTransactionTypeName(transactionType: String): String {
        return when (transactionType.lowercase(Locale.getDefault())) {
            SALE.value -> getString(R.string.sale)
            REFUND.value -> getString(R.string.refund)
            // Unknown or empty (journal entry recovered without data): no crash
            else -> ""
        }
    }

// LISTENERS

    override fun onInvoiceTypeChanged(invoiceType: InvoiceType, selectedValue: String) {
        binding.invoiceTypeSelect.tag = invoiceType.value
        isNewInvoiceTypeCopy = when (invoiceType) {
            COPY -> true
            else -> false
        }

        validateInvoice()
    }

    override fun onTransactionTypeChanged(transactionType: TransactionType, selectedValue: String) {
        binding.invoiceTransactionTypeSelect.tag = transactionType.value
        isNewTransactionTypeRefund = when (transactionType) {
            REFUND -> true
            else -> false
        }

        validateInvoice()
    }

    override fun onPaymentChanged(paymentType: PaymentType, selectedValue: String) {
        binding.invoicePaymentSelect.tag = paymentType.value
    }

    override fun onInvoiceCategoryChanged(invoiceCategory: InvoiceCategory) {
        binding.invoiceCategorySelect.tag = invoiceCategory.value

        validateInvoice()
    }

    override fun setTitle(result: String, option: InvoiceOption) {
        when (option) {
            PAYMENT -> binding.invoicePaymentSelect.text = result
            TRANSACTION -> binding.invoiceTransactionTypeSelect.text = result
            INVOICE -> binding.invoiceTypeSelect.text = result
            CATEGORY -> binding.invoiceCategorySelect.text = result
        }
    }

    private fun formatDate(stringDate: String): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss")
        val writeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss")

        val date: Date? = try {
            dateFormat.parse(stringDate)
        } catch (e: ParseException) {
            null
        }

        return if (date != null) writeFormat.format(date) else ""
    }
}
