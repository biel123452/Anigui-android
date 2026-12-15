package moe.twicestans.anigui.android.data

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

private val IOException.failedBeforeConnecting: Boolean
    get() = this is ConnectException || this is NoRouteToHostException || this is UnknownHostException

// OAuth codes and refresh tokens may be single-use. Only retry failures opening the connection.
internal fun <T> connectAcervoAuth(call: () -> T): T {
    try {
        return try {
            call()
        } catch (error: IOException) {
            if (!error.failedBeforeConnecting) throw error
            call()
        }
    } catch (error: IOException) {
        val message = when (error) {
            is UnknownHostException -> "Não foi possível localizar o servidor de login do Acervo. Troque de rede e tente novamente."
            is ConnectException, is NoRouteToHostException ->
                "Não foi possível conectar ao servidor de login do Acervo. Tente novamente pelo Wi-Fi ou pelos dados móveis."
            is SocketTimeoutException ->
                "O servidor de login do Acervo demorou para responder. Se continuar, tente pelo Wi-Fi ou pelos dados móveis."
            is SSLException ->
                "Não foi possível verificar a conexão segura do Acervo. Confira a data e a hora do celular e tente novamente."
            else -> throw error
        }
        throw IOException(message, error)
    }
}
