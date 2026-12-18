package dev.fileagent.app

import dev.fileagent.app.account.Product
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.stripe.android.PaymentConfiguration
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetResult

/**
 * A see-through screen that only shows Stripe's payment sheet, then closes.
 * Card details go straight to Stripe; File Agent never sees them.
 */
class PayActivity : ComponentActivity() {

    sealed interface Result {
        data object Canceled : Result
        data class Failed(val message: String) : Result
        data class Paid(val product: Product) : Result
    }

    private lateinit var sheet: PaymentSheet
    private lateinit var product: Product

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        product = if (intent.getStringExtra(EXTRA_PRODUCT) == "plus") Product.Plus else Product.TopUp
        sheet = PaymentSheet.Builder(::onPaid).build(this)
        // After a screen rotation the sheet is already showing.
        if (savedInstanceState != null) return
        val secret = intent.getStringExtra(EXTRA_SECRET).orEmpty()
        val key = intent.getStringExtra(EXTRA_KEY).orEmpty()
        if (secret.isBlank() || key.isBlank()) return done(Result.Failed("Couldn't start the payment. Try again."))
        PaymentConfiguration.init(applicationContext, key)
        sheet.presentWithPaymentIntent(
            secret,
            PaymentSheet.Configuration.Builder(merchantDisplayName = "File Agent")
                .allowsDelayedPaymentMethods(false)
                .build(),
        )
    }

    private fun onPaid(r: PaymentSheetResult) = done(
        when (r) {
            is PaymentSheetResult.Completed -> Result.Paid(product)
            is PaymentSheetResult.Canceled -> Result.Canceled
            is PaymentSheetResult.Failed -> Result.Failed(r.error.message ?: "Payment didn't go through.")
        },
    )

    private fun done(r: Result) {
        onResult(r)
        finish()
    }

    companion object {
        private const val EXTRA_SECRET = "secret"
        private const val EXTRA_KEY = "key"
        private const val EXTRA_PRODUCT = "product"

        /** Set by the store to hear how the payment went. */
        var onResult: (Result) -> Unit = {}

        fun intent(context: Context, secret: String, key: String, product: Product) = Intent(context, PayActivity::class.java)
            .putExtra(EXTRA_SECRET, secret)
            .putExtra(EXTRA_KEY, key)
            .putExtra(EXTRA_PRODUCT, if (product == Product.Plus) "plus" else "topup")
    }
}
