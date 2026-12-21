package org.example

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.context
import com.github.ajalt.clikt.core.terminal
import com.github.ajalt.mordant.terminal.Terminal

class AcliCommand : CliktCommand(name = "acli") {

    init {
        context {
            terminal = Terminal()
        }
    }

    override fun run() {
        terminal.println("ACLI — Android Project Engineering CLI")
        terminal.println("Create. Configure. Engineer. Maintain.")
        terminal.println()
        terminal.println("No commands are available yet. Run 'acli --help' for usage.")
    }
}

fun main(args: Array<String>) {
    AcliCommand().main(args)
}