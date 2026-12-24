import SwiftUI

@main
struct Link06App: App {
    @StateObject private var model = AppModel()

    var body: some Scene {
        WindowGroup {
            HomeView(car3d: model.car3d)
                .environmentObject(model)
                .preferredColorScheme(.dark)
        }
    }
}
