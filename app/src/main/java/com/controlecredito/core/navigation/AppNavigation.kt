package com.controlecredito.core.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.controlecredito.feature.calendar.CalendarScreen
import com.controlecredito.feature.dashboard.DashboardScreen
import com.controlecredito.feature.loans.AddLoanScreen
import com.controlecredito.feature.loans.LoansScreen
import com.controlecredito.feature.persons.PersonsScreen
import com.controlecredito.feature.reports.ReportsScreen

object AppRoutes {
    const val ADD_LOAN = "loans/add"
}

enum class Destination(val route: String, val label: String, val icon: ImageVector) {
    Dashboard("dashboard", "Início", Icons.Default.Home),
    Persons("persons", "Clientes", Icons.Default.Person),
    Loans("loans", "Empréstimos", Icons.AutoMirrored.Filled.List),
    Calendar("calendar", "Calendário", Icons.Default.DateRange),
    Reports("reports", "Relatórios", Icons.Default.Info);

    companion object {
        fun isTopLevel(route: String?): Boolean = entries.any { it.route == route }
    }
}

fun NavHostController.navigateToTab(destination: Destination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun AppNavigation() {
    val nav = rememberNavController()
    val current = nav.currentBackStackEntryAsState().value?.destination?.route
    val showBottomBar = Destination.isTopLevel(current) || current == null

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    Destination.entries.forEach { d ->
                        NavigationBarItem(
                            selected = current == d.route,
                            onClick = { nav.navigateToTab(d) },
                            icon = { Icon(d.icon, contentDescription = d.label) },
                            label = {
                                Text(
                                    text = d.label,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(nav, startDestination = Destination.Dashboard.route) {
            composable(Destination.Dashboard.route) {
                DashboardScreen(
                    contentPadding = padding,
                    onAddLoan = { nav.navigate(AppRoutes.ADD_LOAN) },
                    onOpenPersons = { nav.navigateToTab(Destination.Persons) },
                    onOpenLoans = { nav.navigateToTab(Destination.Loans) },
                    onOpenCalendar = { nav.navigateToTab(Destination.Calendar) },
                    onOpenReports = { nav.navigateToTab(Destination.Reports) }
                )
            }
            composable(Destination.Persons.route) { PersonsScreen(padding) }
            composable(Destination.Loans.route) {
                LoansScreen(
                    contentPadding = padding,
                    onAddLoan = { nav.navigate(AppRoutes.ADD_LOAN) }
                )
            }
            composable(AppRoutes.ADD_LOAN) {
                AddLoanScreen(
                    onBack = { nav.popBackStack() },
                    onCreated = {
                        nav.popBackStack()
                        nav.navigateToTab(Destination.Loans)
                    }
                )
            }
            composable(Destination.Calendar.route) { CalendarScreen(padding) }
            composable(Destination.Reports.route) { ReportsScreen(padding) }
        }
    }
}
