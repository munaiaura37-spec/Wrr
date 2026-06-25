package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.example.data.repository.MarketplaceRepository
import com.example.ui.screens.*
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.AuthViewModel
import com.example.viewmodel.ChatViewModel
import com.example.viewmodel.MarketplaceViewModel

// Route definitions
const val ROUTE_ONBOARDING = "onboarding"
const val ROUTE_AUTH = "auth"
const val ROUTE_HOME = "home"
const val ROUTE_SEARCH = "search"
const val ROUTE_POST = "post"
const val ROUTE_CHAT = "chat"
const val ROUTE_PROFILE = "profile"
const val ROUTE_SAVED_ITEMS = "saved_items"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Core singletons manually configured (Simple, robust constructor injections)
        val repository = MarketplaceRepository(applicationContext)
        val authViewModel = AuthViewModel(repository)
        val marketplaceViewModel = MarketplaceViewModel(repository)
        val chatViewModel = ChatViewModel(repository)

        setContent {
            MyApplicationTheme {
                val navController = rememberNavController()
                val currentBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = currentBackStackEntry?.destination?.route

                // Session check states
                val currentSession by repository.currentSession.collectAsState()
                val currentProfile by repository.currentProfile.collectAsState()
                val isSignedIn = currentSession != null

                // Dynamic Bottom Bar visibility logic
                val showBottomBar = currentRoute in listOf(
                    ROUTE_HOME,
                    ROUTE_SEARCH,
                    ROUTE_POST,
                    ROUTE_CHAT,
                    ROUTE_PROFILE
                )

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    bottomBar = {
                        if (showBottomBar) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 8.dp,
                                modifier = Modifier.testTag("bottom_nav_bar")
                            ) {
                                NavigationBarItem(
                                    selected = currentRoute == ROUTE_HOME,
                                    onClick = { 
                                        navController.navigate(ROUTE_HOME) {
                                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        } 
                                    },
                                    icon = { Icon(if (currentRoute == ROUTE_HOME) Icons.Default.Home else Icons.Default.Home, contentDescription = "Home") },
                                    label = { Text("Home") },
                                    modifier = Modifier.testTag("nav_home_tab")
                                )

                                NavigationBarItem(
                                    selected = currentRoute == ROUTE_SEARCH,
                                    onClick = { 
                                        navController.navigate(ROUTE_SEARCH) {
                                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        } 
                                    },
                                    icon = { Icon(if (currentRoute == ROUTE_SEARCH) Icons.Default.Search else Icons.Default.Search, contentDescription = "Search") },
                                    label = { Text("Search") },
                                    modifier = Modifier.testTag("nav_search_tab")
                                )

                                NavigationBarItem(
                                    selected = currentRoute == ROUTE_POST,
                                    onClick = { 
                                        navController.navigate(ROUTE_POST) {
                                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        } 
                                    },
                                    icon = { Icon(if (currentRoute == ROUTE_POST) Icons.Default.AddBox else Icons.Default.AddBox, contentDescription = "Post") },
                                    label = { Text("Post") },
                                    modifier = Modifier.testTag("nav_post_tab")
                                )

                                NavigationBarItem(
                                    selected = currentRoute == ROUTE_CHAT,
                                    onClick = { 
                                        navController.navigate(ROUTE_CHAT) {
                                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        } 
                                    },
                                    icon = { Icon(if (currentRoute == ROUTE_CHAT) Icons.Default.ChatBubble else Icons.Default.ChatBubble, contentDescription = "Chat") },
                                    label = { Text("Chats") },
                                    modifier = Modifier.testTag("nav_chat_tab")
                                )

                                NavigationBarItem(
                                    selected = currentRoute == ROUTE_PROFILE,
                                    onClick = { 
                                        navController.navigate(ROUTE_PROFILE) {
                                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        } 
                                    },
                                    icon = { Icon(if (currentRoute == ROUTE_PROFILE) Icons.Default.AccountCircle else Icons.Default.AccountCircle, contentDescription = "Profile") },
                                    label = { Text("Profile") },
                                    modifier = Modifier.testTag("nav_profile_tab")
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = if (marketplaceViewModel.isOnboardingCompleted()) ROUTE_HOME else ROUTE_ONBOARDING,
                        modifier = Modifier.padding(innerPadding)
                    ) {
                        // Onboarding Flow
                        composable(ROUTE_ONBOARDING) {
                            OnboardingScreen(
                                onCompleteOnboarding = { shouldSignIn ->
                                    marketplaceViewModel.setOnboardingCompleted()
                                    if (shouldSignIn) {
                                        navController.navigate(ROUTE_AUTH) {
                                            popUpTo(ROUTE_ONBOARDING) { inclusive = true }
                                        }
                                    } else {
                                        navController.navigate(ROUTE_HOME) {
                                            popUpTo(ROUTE_ONBOARDING) { inclusive = true }
                                        }
                                    }
                                }
                            )
                        }

                        // Auth Gateway
                        composable(ROUTE_AUTH) {
                            AuthScreen(
                                viewModel = authViewModel,
                                onAuthSuccess = {
                                    navController.navigate(ROUTE_HOME) {
                                        popUpTo(ROUTE_AUTH) { inclusive = true }
                                    }
                                },
                                onSkipToGuest = {
                                    navController.navigate(ROUTE_HOME) {
                                        popUpTo(ROUTE_AUTH) { inclusive = true }
                                    }
                                }
                            )
                        }

                        // Home Feed Dashboard
                        composable(ROUTE_HOME) {
                            HomeScreen(
                                viewModel = marketplaceViewModel,
                                onProductClick = { productId -> navController.navigate("product_details/$productId") },
                                onJobClick = { jobId -> navController.navigate("job_details/$jobId") },
                                onCategoryClick = { categorySlug -> marketplaceViewModel.search("", categorySlug); navController.navigate(ROUTE_SEARCH) },
                                onSearchClick = { navController.navigate(ROUTE_SEARCH) }
                            )
                        }

                        // Broad Search screen
                        composable(ROUTE_SEARCH) {
                            SearchScreen(
                                viewModel = marketplaceViewModel,
                                onProductClick = { productId -> navController.navigate("product_details/$productId") }
                            )
                        }

                        // Posting workspace
                        composable(ROUTE_POST) {
                            PostHubScreen(
                                viewModel = marketplaceViewModel,
                                onPromptSignIn = { navController.navigate(ROUTE_AUTH) },
                                isSignedIn = isSignedIn,
                                profile = currentProfile
                            )
                        }

                        // Active Chats panel
                        composable(ROUTE_CHAT) {
                            ChatListScreen(
                                viewModel = chatViewModel,
                                onChatClick = { chatId, partner -> navController.navigate("chat_thread/$chatId/$partner") },
                                onPromptSignIn = { navController.navigate(ROUTE_AUTH) },
                                isSignedIn = isSignedIn
                            )
                        }

                        // User profile dashboard panel
                        composable(ROUTE_PROFILE) {
                            ProfileScreen(
                                viewModel = marketplaceViewModel,
                                onPromptSignIn = { navController.navigate(ROUTE_AUTH) },
                                onShopSettingsClick = { 
                                    if (currentProfile?.isSeller == true) {
                                        navController.navigate("seller_shop/${currentProfile?.id}")
                                    } else {
                                        navController.navigate(ROUTE_POST)
                                    }
                                },
                                onSavedItemsClick = { navController.navigate(ROUTE_SAVED_ITEMS) },
                                onLogoutClick = { 
                                    authViewModel.logout()
                                    navController.navigate(ROUTE_HOME) {
                                        popUpTo(ROUTE_HOME) { inclusive = true }
                                    }
                                },
                                profile = currentProfile
                            )
                        }

                        // Product information detail card
                        composable(
                            route = "product_details/{productId}",
                            arguments = listOf(navArgument("productId") { type = NavType.StringType })
                        ) { backStackEntry ->
                            val pId = backStackEntry.arguments?.getString("productId") ?: ""
                            ProductDetailsScreen(
                                productId = pId,
                                viewModel = marketplaceViewModel,
                                chatViewModel = chatViewModel,
                                onBackClick = { navController.popBackStack() },
                                onSellerShopClick = { ownerId -> navController.navigate("seller_shop/$ownerId") },
                                onChatNavigate = { roomId, seller -> navController.navigate("chat_thread/$roomId/$seller") },
                                isSignedIn = isSignedIn
                            )
                        }

                        // Vendor unique shop profiles
                        composable(
                            route = "seller_shop/{ownerId}",
                            arguments = listOf(navArgument("ownerId") { type = NavType.StringType })
                        ) { backStackEntry ->
                            val ownerId = backStackEntry.arguments?.getString("ownerId") ?: ""
                            SellerShopScreen(
                                ownerId = ownerId,
                                viewModel = marketplaceViewModel,
                                onProductClick = { pId -> navController.navigate("product_details/$pId") },
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        // Job description details card
                        composable(
                            route = "job_details/{jobId}",
                            arguments = listOf(navArgument("jobId") { type = NavType.StringType })
                        ) { backStackEntry ->
                            val jId = backStackEntry.arguments?.getString("jobId") ?: ""
                            JobDetailsScreen(
                                jobId = jId,
                                viewModel = marketplaceViewModel,
                                chatViewModel = chatViewModel,
                                onChatNavigate = { roomId, companyName -> navController.navigate("chat_thread/$roomId/$companyName") },
                                isSignedIn = isSignedIn,
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        // Saved Favorites items Screen
                        composable(ROUTE_SAVED_ITEMS) {
                            SavedItemsScreen(
                                viewModel = marketplaceViewModel,
                                onProductClick = { pId -> navController.navigate("product_details/$pId") },
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        // Interactive Chat Thread Screen
                        composable(
                            route = "chat_thread/{chatId}/{partnerName}",
                            arguments = listOf(
                                navArgument("chatId") { type = NavType.StringType },
                                navArgument("partnerName") { type = NavType.StringType }
                            )
                        ) { backStackEntry ->
                            val chId = backStackEntry.arguments?.getString("chatId") ?: ""
                            val partner = backStackEntry.arguments?.getString("partnerName") ?: "Seller"
                            
                            ChatThreadScreen(
                                chatId = chId,
                                partnerName = partner,
                                viewModel = chatViewModel,
                                onBackClick = { navController.popBackStack() },
                                currentUserId = currentProfile?.id ?: "",
                                onContextNavigate = { destinationCategory, targetId ->
                                    if (destinationCategory == "product") {
                                        navController.navigate("product_details/$targetId")
                                    } else if (destinationCategory == "job") {
                                        navController.navigate("job_details/$targetId")
                                    } else if (destinationCategory == "shop") {
                                        navController.navigate("seller_shop/$targetId")
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
