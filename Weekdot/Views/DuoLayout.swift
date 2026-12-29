#if os(iOS)
import UIKit

/// 1.1.5: layout for iPhone Duo. Opened, its inner display (1878 x 2670 pixels) is wider than it is high, so the
/// bottom bar and the navigation bar cost a lot of calendar height. Only there do the actions move to a rail on the
/// right; every other iPhone keeps the usual layout, also in landscape.
enum DuoLayout {
    static var isDuoInnerScreen: Bool {
        guard UIDevice.current.userInterfaceIdiom == .phone else { return false }
        let b = UIScreen.main.nativeBounds
        let short = Int(min(b.width, b.height).rounded())
        let long = Int(max(b.width, b.height).rounded())
        return short == 1878 && long == 2670
    }

    static func useSideRail(size: CGSize) -> Bool {
        isDuoInnerScreen && size.width > size.height
    }
}
#endif
