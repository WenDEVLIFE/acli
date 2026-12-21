
package org.example

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.context
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.core.terminal
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.clikt.parameters.options.versionOption


class AcliCommand : CliktCommand(name = "acli") {

    override fun help(context: Context): String =
        "Android Project Engineering CLI."

    init {
        context {
            terminal = Terminal()
        }

        versionOption(AcliVersion.current)
        subcommands(DoctorCommand())
    }

    override fun run() {
        terminal.println("ACLI — Android Project Engineering CLI")
        terminal.println("Create. Configure. Engineer. Maintain.")
        terminal.println()
        terminal.println("No command selected. Run 'acli --help' to see available commands.")
    }
}

class DoctorCommand : CliktCommand(name = "doctor") {

    override fun help(context: Context): String =
        "Check the development environment."

    override fun run() {
        echo("Environment diagnostics are not implemented yet.")
    }
}

fun main(args: Array<String>) {
    AcliCommand().main(args)
}
