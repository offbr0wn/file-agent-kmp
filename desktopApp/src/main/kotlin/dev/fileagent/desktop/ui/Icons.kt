package dev.fileagent.desktop.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** The line icons from the approved design: 24 by 24, one stroke, tinted where they are used. */
object Icons {
    val Folder by lazy { line("M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z") }
    val Image by lazy {
        line(
            "M6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2zM4 16l4.5-4.5 4 4 2.5-2.5L20 17M13.8 9a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z",
        )
    }
    val Document by lazy { line("M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6") }
    val Video by lazy { line("M5 6h8a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-8a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2zM15 10.5l6-3v9l-6-3") }
    val Archive by lazy { line("M4 8h16v11a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1zM3 4h18v4H3zM10 12h4") }
    val Download by lazy { line("M12 3v11M7.5 10L12 14.5 16.5 10M4 17v3h16v-3") }
    val Bin by lazy { line("M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13") }
    val Tick by lazy { line("M5 12.5l4.5 4.5L19 7.5", width = 3f) }
    val Plus by lazy { line("M12 5v14M5 12h14") }
    val Forward by lazy { line("M9 5l7 7-7 7") }
    val Back by lazy { line("M15 5l-7 7 7 7") }
    val Search by lazy { line("M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0zM20 20l-4.3-4.3") }
    val Settings by lazy { line("M4 7h10M18 7h2M4 17h2M10 17h10M14 7a2 2 0 1 0 4 0a2 2 0 1 0 -4 0zM6 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z") }
    val Desktop by lazy { line("M5 4h14a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2zM9 20h6M12 16v4") }
    val Drive by lazy { line("M5 7h14a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-6a2 2 0 0 1 2 -2zM17 12h.01M7 12h5") }
    val Undo by lazy { line("M9 7L4 12l5 5M4 12h11a5 5 0 0 1 0 10h-2") }

    val Info by lazy { line("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0zM12 11v5M12 8h.01") }
    val Clock by lazy { line("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0zM12 7.5V12l3 2") }

    val Up by lazy { line("M12 19V5M6 11l6-6 6 6", width = 2.2f) }
    val Down by lazy { line("M5 9l7 7 7-7", width = 2.4f) }
    val Close by lazy { line("M6 6l12 12M18 6L6 18", width = 2.2f) }
    val Key by lazy { line("M3.5 15a4.5 4.5 0 1 0 9 0a4.5 4.5 0 1 0 -9 0zM11.3 11.7L20 3M16.5 6.5l3 3M13.8 9.2l2 2") }
    val AddPicture by lazy {
        line("M5 5h10a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2zM3 15l4-4 6 6M20 3v6M17 6h6")
    }

    /** The folder with a spark. Same drawing as the phone app's ic_logo.xml, cropped to its edges. */
    val Logo by lazy {
        ImageVector.Builder("Logo", 57.5.dp, 49.dp, 575f, 490f)
            .addGroup(translationX = -225f, translationY = -265f)
            .addPath(PathParser().parsePathString(LOGO).toNodes(), PathFillType.EvenOdd, fill = SolidColor(Color.Black))
            .clearGroup()
            .build()
    }

    private fun line(path: String, width: Float = 1.8f): ImageVector = ImageVector.Builder("Line", 24.dp, 24.dp, 24f, 24f).addPath(
        PathParser().parsePathString(path).toNodes(),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

    private const val LOGO =
        "M 305.667 288.640 C 305.575 288.717 303.553 289.046 301.172 289.371 C 288.551 291.097 276.573 297.435 265.967 " +
            "308 C 254.982 318.943 250.967 326.625 247.413 343.500 C 246.652 347.109 246.548 681.397 247.305 685.575 C " +
            "249.282 696.471 255.454 707.513 264.500 716.335 C 269.992 721.690 284.155 729.391 290.541 730.494 C 295.401 " +
            "731.333 727.911 731.341 733.500 730.502 C 752.201 727.695 772.652 706.744 776.452 686.500 C 777.655 680.093 " +
            "777.290 410.668 776.072 406 C 770.851 385.983 757.360 371.150 738.276 364.444 L 731.500 362.063 635 362.005 C " +
            "581.925 361.973 536.746 361.721 534.603 361.445 C 522.805 359.929 512.145 353.817 504.994 344.469 C 497.234 " +
            "334.325 493.410 329.421 492.930 329 C 492.617 328.725 490.398 325.800 488 322.500 C 485.602 319.200 483.381 " +
            "316.275 483.064 316 C 482.748 315.725 481.309 313.925 479.868 312 C 471.262 300.508 460.215 293.033 447.500 " +
            "290.100 C 443.546 289.188 306.692 287.779 305.667 288.640 Z M 508.631 426.917 C 507.874 427.788 506.523 " +
            "430.188 505.628 432.250 C 504.732 434.313 503.325 437.531 502.500 439.401 C 501.675 441.272 501 443.077 501 " +
            "443.412 C 501 443.747 500.048 446.154 498.884 448.761 C 497.720 451.367 496.089 455.075 495.261 457 C 489.460 " +
            "470.474 481.082 485.846 476.497 491.429 C 464.831 505.634 453.674 513.664 435 521.298 C 422.296 526.491 " +
            "410.203 531 408.981 531 C 408.333 531 406.384 531.614 404.651 532.364 C 402.918 533.114 399.475 534.518 397 " +
            "535.484 C 389.345 538.470 388.185 539.183 387.650 541.232 C 386.856 544.266 391.035 547.420 399.244 549.982 C " +
            "403.235 551.228 406.950 552.583 407.500 552.993 C 408.050 553.404 410.300 554.294 412.500 554.972 C 417.261 " +
            "556.440 433.194 562.510 437.651 564.554 C 439.384 565.350 441.173 566 441.627 566 C 446.180 566 469.327 " +
            "583.930 476.355 592.900 C 482.122 600.261 493.856 623.409 499.724 639 C 501.070 642.575 503.257 647.876 " +
            "504.585 650.780 C 505.913 653.683 507 656.480 507 656.994 C 507 658.558 511.046 660.205 513.423 659.609 C " +
            "515.378 659.118 521.991 648.068 522.003 645.271 C 522.012 643.321 528.953 627.187 535.672 613.500 C 550.822 " +
            "582.639 564.106 572.014 607 556.453 C 611.125 554.956 615.850 553.160 617.500 552.461 C 619.150 551.761 " +
            "622.525 550.602 625 549.885 C 631.094 548.118 635.681 545.328 636.284 543.021 C 637.245 539.349 632.281 " +
            "536.641 614 530.866 C 610.425 529.737 607.072 528.405 606.550 527.906 C 606.028 527.408 604.903 526.997 " +
            "604.050 526.994 C 603.197 526.990 601.375 526.411 600 525.705 C 598.625 525 595.250 523.598 592.500 522.590 C " +
            "560.802 510.972 543.699 493.191 527.970 455.500 C 527.511 454.400 526.384 451.700 525.466 449.500 C 522.736 " +
            "442.960 521.775 440.610 520.966 438.500 C 518.638 432.426 515.910 427.062 514.799 426.376 C 512.639 425.041 " +
            "510.066 425.266 508.631 426.917 Z"
}
