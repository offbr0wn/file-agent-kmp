package dev.fileagent.app

import dev.fileagent.app.account.HostedAccount
import dev.fileagent.app.account.HostedState
import dev.fileagent.app.account.Product
import dev.fileagent.app.account.Store
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * GitHub version: pays inside the app with Stripe's payment sheet (card or Link).
 * Falls back to the Stripe payment page in the browser if the server hasn't switched it on.
 */
fun makeStore(app: Application, hosted: HostedAccount): Store = StripeStore(hosted)

private class StripeStore(private val hosted: HostedAccount) : Store {
    override val prices: StateFlow<Map<Product, String>> =
        MutableStateFlow(mapOf(Product.Plus to "£4.99", Product.TopUp to "£2.99"))

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var onChange: (String?) -> Unit = {}

    /** True from the first tap until the payment sheet closes, so fast taps open only one sheet. */
    @Volatile private var paying = false

    init {
        PayActivity.onResult = { result -> finished(result) }
    }

    override fun ready(product: Product, hosted: HostedState) = hosted.inAppPay || link(product, hosted).isNotBlank()

    override suspend fun buy(activity: Activity, product: Product, hosted: HostedState): String? {
        if (!hosted.inAppPay) return openLink(activity, link(product, hosted))
        if (paying) return null
        paying = true
        return runCatching {
            val (secret, key) = this.hosted.stripePay(if (product == Product.Plus) "plus" else "topup")
            activity.startActivity(PayActivity.intent(activity, secret, key, product))
            null
        }.getOrElse {
            paying = false
            it.message ?: "Couldn't start the payment. Try again."
        }
    }

    override fun sync(onChange: (String?) -> Unit) {
        this.onChange = onChange
    }

    private fun finished(result: PayActivity.Result) {
        paying = false
        when (result) {
            PayActivity.Result.Canceled -> Unit
            is PayActivity.Result.Failed -> onChange(result.message)
            is PayActivity.Result.Paid -> scope.launch {
                onChange(if (result.product == Product.Plus) "Payment done. Plus is starting…" else "Payment done. Adding your messages…")
                // Stripe tells our server a moment later, so check the balance a few times.
                for (wait in listOf(2_000L, 4_000L, 8_000L, 15_000L)) {
                    delay(wait)
                    onChange(null)
                }
                onChange(if (result.product == Product.Plus) "You're on Plus. Thanks!" else "Top-up added. Thanks!")
            }
        }
    }

    private fun openLink(activity: Activity, link: String): String? {
        if (link.isBlank()) return "Payments open soon."
        return runCatching {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
            null
        }.getOrElse { "Can't open the payment page." }
    }

    private fun link(p: Product, h: HostedState) = if (p == Product.Plus) h.planLink else h.packLink
}
